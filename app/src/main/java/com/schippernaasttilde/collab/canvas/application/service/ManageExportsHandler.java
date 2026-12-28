package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.ExportRequested;
import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.ManageExports;
import com.schippernaasttilde.collab.canvas.application.port.out.ExportQueries;
import com.schippernaasttilde.collab.canvas.application.port.out.IntegrationEventPublisher;
import com.schippernaasttilde.collab.canvas.application.port.out.ObjectStore;
import com.schippernaasttilde.collab.canvas.application.view.ExportView;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.ExportNotFound;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidRequest;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.SnapshotError.VersionNotFound;
import com.schippernaasttilde.collab.canvas.domain.factory.CanvasExportFactory;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasExport;
import com.schippernaasttilde.collab.canvas.domain.model.ExportFormat;
import com.schippernaasttilde.collab.canvas.domain.model.ExportId;
import com.schippernaasttilde.collab.canvas.domain.model.ExportStatus;
import com.schippernaasttilde.collab.canvas.domain.model.PageId;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.repository.ExportRepository;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ManageExportsHandler implements ManageExports {

  private static final Logger LOG = LoggerFactory.getLogger(ManageExportsHandler.class);
  private static final int BATCH = 500;

  private final ExportRepository exports;
  private final ExportQueries queries;
  private final ExportOutcomes outcomes;
  private final DocumentGate gate;
  private final ObjectStore store;
  private final IntegrationEventPublisher publisher;
  private final ExportPolicy policy;
  private final CanvasExportFactory factory;
  private final IdGenerator ids;
  private final Clock clock;

  public ManageExportsHandler(
      ExportRepository exports,
      ExportQueries queries,
      ExportOutcomes outcomes,
      DocumentGate gate,
      ObjectStore store,
      IntegrationEventPublisher publisher,
      ExportPolicy policy,
      CanvasExportFactory factory,
      IdGenerator ids,
      Clock clock) {
    this.exports = exports;
    this.queries = queries;
    this.outcomes = outcomes;
    this.gate = gate;
    this.store = store;
    this.publisher = publisher;
    this.policy = policy;
    this.factory = factory;
    this.ids = ids;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, UUID> request(NewExport it) {
    return gate.viewable(it.userId(), it.documentId())
        .flatMap(
            access -> page(it.pageId()).flatMap(page -> request(it, access, page.orElse(null))))
        .mapLeft(CanvasFailures::of);
  }

  private static Either<CanvasError, Optional<PageId>> page(String id) {
    return id == null
        ? Either.right(Optional.empty())
        : PageId.validateThenCreate(id)
            .toEither()
            .<CanvasError>mapLeft(error -> new InvalidRequest(List.of(error)))
            .map(Optional::of);
  }

  private Either<CanvasError, UUID> request(NewExport it, DocumentGate.Access access, PageId page) {
    var document = access.document();
    if (document.snapshotVersion() == 0) {
      return Either.left(new VersionNotFound(0));
    }
    var export =
        factory.request(document, ExportFormat.valueOf(it.format().name()), page, access.user());
    exports.save(export);
    publisher.publish(
        new ExportRequested(
            ids.next(),
            clock.instant(),
            document.workspaceId().value(),
            export.id().value(),
            document.id().value(),
            export.snapshotVersion(),
            ExportRequested.Format.valueOf(it.format().name()),
            it.pageId(),
            it.scale(),
            it.userId()));
    return Either.right(export.id().value());
  }

  @Override
  public Either<CanvasFailure, ExportView> get(UUID userId, UUID exportId) {
    var id = new ExportId(exportId);
    return exports
        .findById(id)
        .filter(it -> it.requestedBy().equals(new UserId(userId)))
        .filter(it -> it.createdAt().plus(policy.keepFor()).isAfter(clock.instant()))
        .flatMap(it ->
            gate.viewable(userId, it.documentId().value())
                .map(access -> view(it, access.document()))
                .toJavaOptional())
        .<Either<CanvasError, ExportView>>map(Either::right)
        .orElseGet(() -> Either.left(new ExportNotFound(id)))
        .mapLeft(CanvasFailures::of);
  }

  private ExportView view(CanvasExport it, CanvasDocument document) {
    var extension = "." + it.format().name().toLowerCase(Locale.ROOT);
    return new ExportView(
        it.id().value(),
        it.documentId().value(),
        it.snapshotVersion(),
        ExportView.Format.valueOf(it.format().name()),
        ExportView.Status.valueOf(it.status().name()),
        it.status() == ExportStatus.COMPLETED
            ? store.export(it.objectKey(), document.title().value() + extension)
            : null,
        it.createdAt());
  }

  @Override
  public void complete(UUID exportId, String objectKey) {
    outcomes.apply(exportId, it -> it.complete(objectKey));
  }

  @Override
  public void fail(UUID exportId, String reason) {
    LOG.warn("Export {} failed: {}", exportId, reason);
    outcomes.apply(exportId, it -> it.fail(reason));
  }

  @Override
  public void failStuck() {
    queries
        .requestedBefore(clock.instant().minus(policy.timeout()), BATCH)
        .forEach(it -> fail(it, "No answer from the worker"));
  }

  /** Files first: the other way round, a crash leaves files that nobody finds again. */
  @Override
  public void deleteExpired() {
    List<ExportQueries.Expired> batch;
    do {
      batch = queries.createdBefore(clock.instant().minus(policy.keepFor()), BATCH);
      var keys =
          batch.stream().map(ExportQueries.Expired::objectKey).filter(Objects::nonNull).toList();
      if (!keys.isEmpty()) {
        store.deleteExports(keys);
      }
      queries.delete(batch.stream().map(ExportQueries.Expired::id).toList());
    } while (batch.size() == BATCH);
  }
}
