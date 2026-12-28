package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.StoreSnapshots;
import com.schippernaasttilde.collab.canvas.application.port.out.CanvasMetrics;
import com.schippernaasttilde.collab.canvas.application.port.out.DocumentQueries;
import com.schippernaasttilde.collab.canvas.application.port.out.ProjectionInspector;
import com.schippernaasttilde.collab.canvas.application.view.StateView;
import com.schippernaasttilde.collab.canvas.application.view.StoredSnapshot;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.DocumentNotFound;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput.EmptyState;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidRequest;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.SnapshotError.CollaborationOn;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.SnapshotError.StaleBaseVersion;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.SnapshotError.StateTooLarge;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.SnapshotError.VersionNotFound;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.model.ProjectionStatus;
import com.schippernaasttilde.collab.canvas.domain.model.SnapshotContent;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.repository.DocumentRepository;
import com.schippernaasttilde.collab.canvas.domain.repository.SnapshotRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.io.InputStream;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class StoreSnapshotsHandler implements StoreSnapshots {

  private static final Logger LOG = LoggerFactory.getLogger(StoreSnapshotsHandler.class);

  private final DocumentRepository documents;
  private final SnapshotRepository snapshots;
  private final DocumentQueries queries;
  private final DocumentGate gate;
  private final DocumentViews views;
  private final ProjectionInspector projections;
  private final DocumentAnnouncer announcer;
  private final CanvasMetrics metrics;
  private final CanvasPolicy policy;
  private final Clock clock;

  public StoreSnapshotsHandler(
      DocumentRepository documents,
      SnapshotRepository snapshots,
      DocumentQueries queries,
      DocumentGate gate,
      DocumentViews views,
      ProjectionInspector projections,
      DocumentAnnouncer announcer,
      CanvasMetrics metrics,
      CanvasPolicy policy,
      Clock clock) {
    this.documents = documents;
    this.snapshots = snapshots;
    this.queries = queries;
    this.gate = gate;
    this.views = views;
    this.projections = projections;
    this.announcer = announcer;
    this.metrics = metrics;
    this.policy = policy;
    this.clock = clock;
  }

  @Override
  public Either<CanvasFailure, StateView> latestState(UUID userId, UUID documentId) {
    return gate.viewable(userId, documentId)
        .flatMap(it -> latest(it.document()))
        .mapLeft(CanvasFailures::of);
  }

  @Override
  public Either<CanvasFailure, StateView> latestState(UUID documentId) {
    return documents
        .findById(new DocumentId(documentId))
        .filter(it -> !it.isDeleted())
        .map(this::latest)
        .orElseGet(() -> Either.left(new DocumentNotFound(new DocumentId(documentId))))
        .mapLeft(CanvasFailures::of);
  }

  private Either<CanvasError, StateView> latest(CanvasDocument document) {
    if (document.snapshotVersion() == 0) {
      return Either.right(
          new StateView(document.workspaceId().value(), 0, 0, InputStream.nullInputStream()));
    }
    return queries
        .state(document.id().value(), document.snapshotVersion())
        .<Either<CanvasError, StateView>>map(Either::right)
        .orElseGet(() -> Either.left(new VersionNotFound(document.snapshotVersion())));
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, StoredSnapshot> store(SyncedState it) {
    var id = new DocumentId(it.documentId());
    return documents
        .findAndLock(id)
        .filter(document -> !document.isDeleted())
        .<Either<CanvasError, CanvasDocument>>map(Either::right)
        .orElseGet(() -> Either.left(new DocumentNotFound(id)))
        .flatMap(document ->
            snapshots
                .findByStreamId(id, it.streamId())
                .<Either<CanvasError, StoredSnapshot>>map(
                    stored -> Either.right(result(stored.version(), stored.stateBytes())))
                .orElseGet(() ->
                    add(
                        document,
                        it.baseVersion(),
                        it.state(),
                        it.projection(),
                        it.editorIds().stream().distinct().map(UserId::new).toList(),
                        it.yjsVersion(),
                        it.streamId())))
        .mapLeft(CanvasFailures::of);
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, StoredSnapshot> saveSingleUser(SingleUserState it) {
    return gate.lockForEditing(it.userId(), it.documentId())
        .flatMap(access -> {
          var document = access.document();
          return views.isCollaborationOn(document.workspaceId())
              ? Either.left(new CollaborationOn(document.workspaceId()))
              : add(
                  document,
                  it.baseVersion(),
                  it.state(),
                  it.projection(),
                  List.of(access.user()),
                  it.yjsVersion(),
                  null);
        })
        .mapLeft(CanvasFailures::of);
  }

  private Either<CanvasError, StoredSnapshot> add(
      CanvasDocument document,
      long baseVersion,
      byte[] state,
      byte[] projection,
      List<UserId> editors,
      String yjsVersion,
      String streamId) {
    if (state.length == 0) {
      return Either.left(new InvalidRequest(List.of(new EmptyState())));
    }
    if (state.length > policy.hardLimitBytes()) {
      return Either.left(new StateTooLarge(state.length, policy.hardLimitBytes()));
    }
    var start = clock.instant();
    // First, because checking the projection costs much more.
    if (baseVersion != document.snapshotVersion()) {
      metrics.snapshotConflict();
      return Either.left(new StaleBaseVersion(document.snapshotVersion()));
    }
    var inspected = projections.inspect(document.id().value(), projection);
    if (inspected.isEmpty()) {
      metrics.projectionInvalid();
      LOG.warn("Document {} has no valid projection", document.id().value());
    }
    var now = clock.instant();
    var status = inspected.isPresent() ? ProjectionStatus.OK : ProjectionStatus.INVALID;
    return document
        .recordSnapshot(baseVersion, state.length, status, now)
        .map(version -> {
          documents.save(document);
          snapshots.add(
              document.id(),
              version,
              new SnapshotContent(
                  state,
                  inspected.map(ProjectionInspector.Inspected::json).orElse(null),
                  inspected.map(ProjectionInspector.Inspected::schemaVersion).orElse(0),
                  editors,
                  yjsVersion,
                  streamId),
              now);
          announcer.changed(
              document,
              inspected.map(ProjectionInspector.Inspected::plainText).orElse(""),
              editors);
          metrics.snapshotStored(state.length, Duration.between(start, clock.instant()));
          return result(version, state.length);
        });
  }

  private StoredSnapshot result(long version, long bytes) {
    return new StoredSnapshot(version, bytes > policy.softLimitBytes());
  }
}
