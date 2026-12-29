package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.StoreSnapshotUseCase;
import com.schippernaasttilde.collab.canvas.application.view.StoredSnapshot;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.DocumentNotFound;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.repository.DocumentRepository;
import com.schippernaasttilde.collab.canvas.domain.repository.SnapshotRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;

public class StoreSnapshotHandler implements StoreSnapshotUseCase {

  private final DocumentRepository documents;
  private final SnapshotRepository snapshots;
  private final SnapshotWriter writer;

  public StoreSnapshotHandler(
      DocumentRepository documents, SnapshotRepository snapshots, SnapshotWriter writer) {
    this.documents = documents;
    this.snapshots = snapshots;
    this.writer = writer;
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, StoredSnapshot> handle(StoreSnapshot command) {
    var id = new DocumentId(command.documentId());
    return documents
        .findAndLock(id)
        .filter(document -> !document.isDeleted())
        .<Either<CanvasError, CanvasDocument>>map(Either::right)
        .orElseGet(() -> Either.left(new DocumentNotFound(id)))
        .flatMap(document ->
            snapshots
                .findByStreamId(id, command.streamId())
                .<Either<CanvasError, StoredSnapshot>>map(
                    stored -> Either.right(writer.result(stored.version(), stored.stateBytes())))
                .orElseGet(() ->
                    writer.add(
                        document,
                        command.baseVersion(),
                        command.state(),
                        command.projection(),
                        command.editorIds().stream().map(UserId::new).toList(),
                        command.yjsVersion(),
                        command.streamId())))
        .mapLeft(CanvasFailures::of);
  }
}
