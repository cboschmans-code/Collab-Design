package com.schippernaasttilde.collab.canvas.adapter.out.persistence;

import com.schippernaasttilde.collab.canvas.application.port.out.DocumentRecord;
import com.schippernaasttilde.collab.canvas.application.port.out.DocumentRecords;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Writes at once: the rows of snapshots that follow over JDBC refer to the document. */
@Component
class JpaDocumentRecords implements DocumentRecords {

  private final JpaDocuments documents;
  private final DocumentMapper mapper;

  JpaDocumentRecords(JpaDocuments documents, DocumentMapper mapper) {
    this.documents = documents;
    this.mapper = mapper;
  }

  @Override
  public Optional<DocumentRecord> findById(UUID id) {
    return documents.findById(id).map(mapper::toRecord);
  }

  @Override
  public Optional<DocumentRecord> findAndLock(UUID id) {
    return documents.findWithLockById(id).map(mapper::toRecord);
  }

  @Override
  public void save(DocumentRecord document) {
    documents.saveAndFlush(mapper.toEntity(document));
  }
}
