package com.schippernaasttilde.collab.canvas.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The table of snapshots. Their bytes, of up to 20 MB, are only written here. */
public interface SnapshotRecords {

  /**
   * What there is to store. The state is not copied on the way.
   *
   * @param projection null when it is missing or not valid
   * @param schemaVersion of the projection, 0 without one
   * @param streamId the last entry of the Redis stream that is in it, null without collaboration
   */
  record NewSnapshot(
      byte[] state,
      String projection,
      int schemaVersion,
      List<UUID> editorIds,
      String yjsVersion,
      String streamId) {}

  void add(UUID documentId, long version, NewSnapshot snapshot, Instant now);

  /** Copies one snapshot, without reading it, as the first one of another document. */
  void copy(UUID from, long version, UUID to, Instant now);

  Optional<SnapshotRecord> find(UUID documentId, long version);

  /** The version that was stored for this entry of the Redis stream. */
  Optional<SnapshotRecord> findByStreamId(UUID documentId, String streamId);

  Optional<String> projection(UUID documentId, long version);

  void name(UUID documentId, long version, String name, UUID by);
}
