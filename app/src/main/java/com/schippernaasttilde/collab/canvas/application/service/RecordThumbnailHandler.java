package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.RecordThumbnailUseCase;
import com.schippernaasttilde.collab.canvas.application.port.out.SyncNotifier;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.repository.DocumentRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;

public class RecordThumbnailHandler implements RecordThumbnailUseCase {

  private final DocumentRepository documents;
  private final SyncNotifier sync;

  public RecordThumbnailHandler(DocumentRepository documents, SyncNotifier sync) {
    this.documents = documents;
    this.sync = sync;
  }

  /** Also of a deleted document: retention has to know the file to delete it. */
  @Override
  @UseCaseTransaction
  public void handle(RecordThumbnail command) {
    documents
        .findAndLock(new DocumentId(command.documentId()))
        .ifPresent(it -> {
          it.setThumbnail(command.objectKey());
          documents.save(it);
          if (!it.isDeleted()) {
            sync.thumbnailUpdated(command.documentId(), command.snapshotVersion());
          }
        });
  }
}
