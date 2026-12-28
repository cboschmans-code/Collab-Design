package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.SnapshotData;
import com.schippernaasttilde.collab.canvas.application.port.in.ReadSnapshots;
import com.schippernaasttilde.collab.canvas.application.port.out.DocumentQueries;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.repository.DocumentRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** In both roles: the worker renders thumbnails and exports from it. */
@Service
class ReadSnapshotsHandler implements ReadSnapshots {

  private final DocumentRepository documents;
  private final DocumentQueries queries;

  ReadSnapshotsHandler(DocumentRepository documents, DocumentQueries queries) {
    this.documents = documents;
    this.queries = queries;
  }

  @Override
  public Optional<SnapshotData> latest(UUID documentId) {
    return documents
        .findById(new DocumentId(documentId))
        .filter(it -> !it.isDeleted())
        .flatMap(it -> queries.snapshot(documentId, it.snapshotVersion()));
  }

  @Override
  public Optional<SnapshotData> version(UUID documentId, long version) {
    return queries.snapshot(documentId, version);
  }
}
