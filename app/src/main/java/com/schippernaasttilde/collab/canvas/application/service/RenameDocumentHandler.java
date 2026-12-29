package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.RenameDocumentUseCase;
import com.schippernaasttilde.collab.canvas.application.port.out.SyncNotifier;
import com.schippernaasttilde.collab.canvas.domain.repository.DocumentRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.List;

public class RenameDocumentHandler implements RenameDocumentUseCase {

  private final DocumentRepository documents;
  private final DocumentGate gate;
  private final DocumentAnnouncer announcer;
  private final SyncNotifier sync;
  private final Clock clock;

  public RenameDocumentHandler(
      DocumentRepository documents,
      DocumentGate gate,
      DocumentAnnouncer announcer,
      SyncNotifier sync,
      Clock clock) {
    this.documents = documents;
    this.gate = gate;
    this.announcer = announcer;
    this.sync = sync;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, Void> handle(RenameDocument command) {
    return gate.lockForEditing(command.userId(), command.documentId())
        .<Void>flatMap(access -> {
          var document = access.document();
          var before = document.title();
          return document
              .rename(command.title(), clock.instant())
              .map(ok -> {
                if (!document.title().equals(before)) {
                  documents.save(document);
                  announcer.changed(document, List.of(access.user()));
                  sync.renamed(document.id().value(), document.title().value());
                }
                return null;
              });
        })
        .mapLeft(CanvasFailures::of);
  }
}
