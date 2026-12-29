package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.QueryExports;
import com.schippernaasttilde.collab.canvas.application.port.out.ObjectStore;
import com.schippernaasttilde.collab.canvas.application.view.ExportView;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.ExportNotFound;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasExport;
import com.schippernaasttilde.collab.canvas.domain.model.ExportId;
import com.schippernaasttilde.collab.canvas.domain.model.ExportStatus;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.repository.ExportRepository;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.Locale;
import java.util.UUID;

public class QueryExportsHandler implements QueryExports {

  private final ExportRepository exports;
  private final DocumentGate gate;
  private final ObjectStore store;
  private final ExportPolicy policy;
  private final Clock clock;

  public QueryExportsHandler(
      ExportRepository exports,
      DocumentGate gate,
      ObjectStore store,
      ExportPolicy policy,
      Clock clock) {
    this.exports = exports;
    this.gate = gate;
    this.store = store;
    this.policy = policy;
    this.clock = clock;
  }

  @Override
  public Either<CanvasFailure, ExportView> export(UUID userId, UUID exportId) {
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
}
