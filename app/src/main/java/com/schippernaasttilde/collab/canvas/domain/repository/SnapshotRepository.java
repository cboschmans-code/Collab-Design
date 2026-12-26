package com.schippernaasttilde.collab.canvas.domain.repository;

import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.model.Snapshot;
import com.schippernaasttilde.collab.canvas.domain.model.SnapshotContent;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.VersionName;
import java.time.Instant;
import java.util.Optional;
import org.jmolecules.ddd.annotation.Repository;

@Repository
public interface SnapshotRepository {

  void add(DocumentId documentId, long version, SnapshotContent content, Instant now);

  /** Copies one snapshot, without reading it, as the first one of another document. */
  void copy(DocumentId from, long version, DocumentId to, Instant now);

  Optional<Snapshot> find(DocumentId documentId, long version);

  /** The version that was stored for this entry of the Redis stream. */
  Optional<Snapshot> findByStreamId(DocumentId documentId, String streamId);

  Optional<String> projection(DocumentId documentId, long version);

  void name(DocumentId documentId, long version, VersionName name, UserId by);
}
