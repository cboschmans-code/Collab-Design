package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.DuplicateDocumentUseCase;
import com.schippernaasttilde.collab.canvas.application.view.DocumentView;
import com.schippernaasttilde.collab.canvas.domain.factory.CanvasDocumentFactory;
import com.schippernaasttilde.collab.canvas.domain.repository.DocumentRepository;
import com.schippernaasttilde.collab.canvas.domain.repository.SnapshotRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;

public class DuplicateDocumentHandler implements DuplicateDocumentUseCase {

  private final DocumentRepository documents;
  private final SnapshotRepository snapshots;
  private final DocumentGate gate;
  private final NewDocuments newDocuments;
  private final CanvasDocumentFactory factory;
  private final Clock clock;

  public DuplicateDocumentHandler(
      DocumentRepository documents,
      SnapshotRepository snapshots,
      DocumentGate gate,
      NewDocuments newDocuments,
      CanvasDocumentFactory factory,
      Clock clock) {
    this.documents = documents;
    this.snapshots = snapshots;
    this.gate = gate;
    this.newDocuments = newDocuments;
    this.factory = factory;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, DocumentView> handle(DuplicateDocument command) {
    return gate.viewable(command.userId(), command.documentId())
        .flatMap(access ->
            newDocuments
                .requireCreator(access.user(), access.document().workspaceId())
                .map(role -> {
                  var original = access.document();
                  var copy = factory.copy(original, access.user());
                  documents.save(copy);
                  if (original.snapshotVersion() > 0) {
                    snapshots.copy(
                        original.id(), original.snapshotVersion(), copy.id(), clock.instant());
                  }
                  return newDocuments.announce(copy, role);
                }))
        .mapLeft(CanvasFailures::of);
  }
}
