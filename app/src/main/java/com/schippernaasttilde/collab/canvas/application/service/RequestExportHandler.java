package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.ExportRequested;
import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.RequestExportUseCase;
import com.schippernaasttilde.collab.canvas.application.port.out.IntegrationEventPublisher;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.SnapshotError.VersionNotFound;
import com.schippernaasttilde.collab.canvas.domain.factory.CanvasExportFactory;
import com.schippernaasttilde.collab.canvas.domain.model.ExportFormat;
import com.schippernaasttilde.collab.canvas.domain.model.PageId;
import com.schippernaasttilde.collab.canvas.domain.repository.ExportRepository;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

public class RequestExportHandler implements RequestExportUseCase {

  private final ExportRepository exports;
  private final DocumentGate gate;
  private final IntegrationEventPublisher publisher;
  private final CanvasExportFactory factory;
  private final IdGenerator ids;
  private final Clock clock;

  public RequestExportHandler(
      ExportRepository exports,
      DocumentGate gate,
      IntegrationEventPublisher publisher,
      CanvasExportFactory factory,
      IdGenerator ids,
      Clock clock) {
    this.exports = exports;
    this.gate = gate;
    this.publisher = publisher;
    this.factory = factory;
    this.ids = ids;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, UUID> handle(RequestExport command) {
    return gate.viewable(command.userId(), command.documentId())
        .flatMap(access ->
            page(command.pageId()).flatMap(page -> request(command, access, page.orElse(null))))
        .mapLeft(CanvasFailures::of);
  }

  private static Either<CanvasError, Optional<PageId>> page(String id) {
    return id == null
        ? Either.right(Optional.empty())
        : PageId.validateThenCreate(id)
            .toEither()
            .<CanvasError>mapLeft(error -> error)
            .map(Optional::of);
  }

  private Either<CanvasError, UUID> request(
      RequestExport command, DocumentGate.Access access, PageId page) {
    var document = access.document();
    if (document.snapshotVersion() == 0) {
      return Either.left(new VersionNotFound(0));
    }
    var export =
        factory.request(
            document, ExportFormat.valueOf(command.format().name()), page, access.user());
    exports.save(export);
    publisher.publish(
        new ExportRequested(
            ids.next(),
            clock.instant(),
            document.workspaceId().value(),
            export.id().value(),
            document.id().value(),
            export.snapshotVersion(),
            ExportRequested.Format.valueOf(command.format().name()),
            command.pageId(),
            command.scale(),
            command.userId()));
    return Either.right(export.id().value());
  }
}
