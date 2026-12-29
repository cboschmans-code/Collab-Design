package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.out.CanvasMetrics;
import com.schippernaasttilde.collab.canvas.application.port.out.ProjectionInspector;
import com.schippernaasttilde.collab.canvas.application.view.StoredSnapshot;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.SnapshotError.StaleBaseVersion;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.ProjectionStatus;
import com.schippernaasttilde.collab.canvas.domain.model.SnapshotContent;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.repository.DocumentRepository;
import com.schippernaasttilde.collab.canvas.domain.repository.SnapshotRepository;
import io.vavr.control.Either;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** What storing for canvas sync and for a single user share. */
public class SnapshotWriter {

  private static final Logger LOG = LoggerFactory.getLogger(SnapshotWriter.class);

  private final DocumentRepository documents;
  private final SnapshotRepository snapshots;
  private final ProjectionInspector projections;
  private final DocumentAnnouncer announcer;
  private final CanvasMetrics metrics;
  private final CanvasPolicy policy;
  private final Clock clock;

  public SnapshotWriter(
      DocumentRepository documents,
      SnapshotRepository snapshots,
      ProjectionInspector projections,
      DocumentAnnouncer announcer,
      CanvasMetrics metrics,
      CanvasPolicy policy,
      Clock clock) {
    this.documents = documents;
    this.snapshots = snapshots;
    this.projections = projections;
    this.announcer = announcer;
    this.metrics = metrics;
    this.policy = policy;
    this.clock = clock;
  }

  Either<CanvasError, StoredSnapshot> add(
      CanvasDocument document,
      long baseVersion,
      byte[] state,
      byte[] projection,
      List<UserId> editors,
      String yjsVersion,
      String streamId) {
    var start = clock.instant();
    // First, because checking the projection costs much more.
    return document
        .checkSnapshot(baseVersion, state.length, policy.hardLimitBytes())
        .peekLeft(error -> {
          if (error instanceof StaleBaseVersion) {
            metrics.snapshotConflict();
          }
        })
        .flatMap(ok ->
            record(document, baseVersion, state, projection, editors, yjsVersion, streamId, start));
  }

  private Either<CanvasError, StoredSnapshot> record(
      CanvasDocument document,
      long baseVersion,
      byte[] state,
      byte[] projection,
      List<UserId> editors,
      String yjsVersion,
      String streamId,
      Instant start) {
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

  StoredSnapshot result(long version, long bytes) {
    return new StoredSnapshot(version, bytes > policy.softLimitBytes());
  }
}
