package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.ManageThumbnails;
import com.schippernaasttilde.collab.canvas.application.port.out.ObjectStore;
import com.schippernaasttilde.collab.canvas.application.port.out.SyncNotifier;
import com.schippernaasttilde.collab.canvas.application.view.SignedLink;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.ThumbnailNotFound;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.repository.DocumentRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.util.UUID;

public class ManageThumbnailsHandler implements ManageThumbnails {

  private final DocumentRepository documents;
  private final DocumentGate gate;
  private final ObjectStore store;
  private final SyncNotifier sync;

  public ManageThumbnailsHandler(
      DocumentRepository documents, DocumentGate gate, ObjectStore store, SyncNotifier sync) {
    this.documents = documents;
    this.gate = gate;
    this.store = store;
    this.sync = sync;
  }

  @Override
  public Either<CanvasFailure, SignedLink> link(UUID userId, UUID documentId) {
    return gate.viewable(userId, documentId)
        .flatMap(it ->
            it.document()
                .thumbnailKey()
                .<Either<CanvasError, SignedLink>>map(key -> Either.right(store.thumbnail(key)))
                .orElseGet(() -> Either.left(new ThumbnailNotFound(it.document().id()))))
        .mapLeft(CanvasFailures::of);
  }

  /** Also of a deleted document: retention has to know the file to delete it. */
  @Override
  @UseCaseTransaction
  public void created(UUID documentId, long snapshotVersion, String objectKey) {
    documents
        .findAndLock(new DocumentId(documentId))
        .ifPresent(it -> {
          it.setThumbnail(objectKey);
          documents.save(it);
          if (!it.isDeleted()) {
            sync.thumbnailUpdated(documentId, snapshotVersion);
          }
        });
  }
}
