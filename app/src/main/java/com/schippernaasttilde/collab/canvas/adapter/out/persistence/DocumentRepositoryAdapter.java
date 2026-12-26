package com.schippernaasttilde.collab.canvas.adapter.out.persistence;

import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.repository.DocumentRepository;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Writes at once: the rows of snapshots that follow over JDBC refer to the document. */
@Component
class DocumentRepositoryAdapter implements DocumentRepository {

  private final JpaDocuments documents;
  private final DocumentMapper mapper;

  DocumentRepositoryAdapter(JpaDocuments documents, DocumentMapper mapper) {
    this.documents = documents;
    this.mapper = mapper;
  }

  @Override
  public Optional<CanvasDocument> findById(DocumentId id) {
    return documents.findById(id.value()).map(this::toDomain);
  }

  @Override
  public Optional<CanvasDocument> findAndLock(DocumentId id) {
    return documents.findWithLockById(id.value()).map(this::toDomain);
  }

  @Override
  public void save(CanvasDocument document) {
    documents.saveAndFlush(mapper.toEntity(document.state()));
  }

  private CanvasDocument toDomain(DocumentEntity entity) {
    return CanvasDocument.restore(mapper.toState(entity));
  }
}
