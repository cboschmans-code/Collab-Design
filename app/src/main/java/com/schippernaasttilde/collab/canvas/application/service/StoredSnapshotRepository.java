package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.out.SnapshotRecords;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.model.Snapshot;
import com.schippernaasttilde.collab.canvas.domain.model.SnapshotContent;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.VersionName;
import com.schippernaasttilde.collab.canvas.domain.repository.SnapshotRepository;
import java.time.Instant;
import java.util.Optional;
import org.springframework.stereotype.Service;

/** Turns stored records into the domain and back, so that adapters never see it. */
@Service
class StoredSnapshotRepository implements SnapshotRepository {

  private final SnapshotRecords records;

  StoredSnapshotRepository(SnapshotRecords records) {
    this.records = records;
  }

  @Override
  public void add(DocumentId documentId, long version, SnapshotContent content, Instant now) {
    records.add(documentId.value(), version, SnapshotRecordMapper.toRecord(content), now);
  }

  @Override
  public void copy(DocumentId from, long version, DocumentId to, Instant now) {
    records.copy(from.value(), version, to.value(), now);
  }

  @Override
  public Optional<Snapshot> find(DocumentId documentId, long version) {
    return records.find(documentId.value(), version).map(SnapshotRecordMapper::toDomain);
  }

  @Override
  public Optional<Snapshot> findByStreamId(DocumentId documentId, String streamId) {
    return records.findByStreamId(documentId.value(), streamId).map(SnapshotRecordMapper::toDomain);
  }

  @Override
  public Optional<String> projection(DocumentId documentId, long version) {
    return records.projection(documentId.value(), version);
  }

  @Override
  public void name(DocumentId documentId, long version, VersionName name, UserId by) {
    records.name(documentId.value(), version, name.value(), by.value());
  }
}
