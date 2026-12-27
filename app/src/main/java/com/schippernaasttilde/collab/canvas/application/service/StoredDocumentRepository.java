package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.out.DocumentRecords;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.repository.DocumentRepository;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Turns stored records into the domain and back, so that adapters never see it. */
@Service
class StoredDocumentRepository implements DocumentRepository {

  private final DocumentRecords records;

  StoredDocumentRepository(DocumentRecords records) {
    this.records = records;
  }

  @Override
  public Optional<CanvasDocument> findById(DocumentId id) {
    return records.findById(id.value()).map(DocumentRecordMapper::toDomain);
  }

  @Override
  public Optional<CanvasDocument> findAndLock(DocumentId id) {
    return records.findAndLock(id.value()).map(DocumentRecordMapper::toDomain);
  }

  @Override
  public void save(CanvasDocument document) {
    records.save(DocumentRecordMapper.toRecord(document));
  }
}
