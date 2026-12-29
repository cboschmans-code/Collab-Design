package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.DeleteDocumentUseCase;
import com.schippernaasttilde.collab.canvas.application.port.out.AuditTrail;
import com.schippernaasttilde.collab.canvas.application.port.out.SyncNotifier;
import com.schippernaasttilde.collab.canvas.domain.repository.DocumentRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.Map;

public class DeleteDocumentHandler implements DeleteDocumentUseCase {

  private final DocumentRepository documents;
  private final DocumentGate gate;
  private final DocumentAnnouncer announcer;
  private final SyncNotifier sync;
  private final AuditTrail audit;
  private final Clock clock;

  public DeleteDocumentHandler(
      DocumentRepository documents,
      DocumentGate gate,
      DocumentAnnouncer announcer,
      SyncNotifier sync,
      AuditTrail audit,
      Clock clock) {
    this.documents = documents;
    this.gate = gate;
    this.announcer = announcer;
    this.sync = sync;
    this.audit = audit;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, Void> handle(DeleteDocument command) {
    var documentId = command.documentId();
    return gate.lockForManaging(command.userId(), documentId)
        .<Void>map(access -> {
          var document = access.document();
          document.delete(clock.instant());
          documents.save(document);
          announcer.deleted(document, access.user());
          audit.record(
              document.workspaceId().value(),
              access.user().value(),
              "DOCUMENT_DELETED",
              Map.of("documentId", documentId.toString()));
          sync.deleted(documentId);
          sync.accessChangedForEveryone(documentId);
          return null;
        })
        .mapLeft(CanvasFailures::of);
  }
}
