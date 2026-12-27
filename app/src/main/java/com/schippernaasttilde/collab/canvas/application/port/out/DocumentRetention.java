package com.schippernaasttilde.collab.canvas.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface DocumentRetention {

  /**
   * @param objectKeys its files in object storage
   */
  record Expired(UUID id, UUID workspaceId, List<String> objectKeys) {}

  /** Locks them until the transaction ends. */
  List<Expired> deletedBefore(Instant cutoff, Set<UUID> skipWorkspaces, int limit);

  List<Expired> ofWorkspace(UUID workspaceId, int limit);

  /** With everything that belongs to them, except exports: those expire by themselves. */
  void purge(List<UUID> documentIds);

  /** Erases comments that were deleted before the cutoff. Returns how many. */
  int purgeComments(Instant cutoff, Set<UUID> skipWorkspaces, int limit);

  void purgeSettings(UUID workspaceId);

  /** Documents after this id with automatic snapshots from before the cutoff, in order of id. */
  List<Thinnable> withOldSnapshots(Instant cutoff, UUID after, int limit);

  record Thinnable(UUID documentId, UUID workspaceId, long latestVersion) {}

  /** One that nobody gave a name. */
  record Automatic(long version, Instant createdAt) {}

  List<Automatic> automaticSnapshots(UUID documentId);

  /** Skips what was named, or became the latest, in the meantime. */
  int deleteSnapshots(UUID documentId, List<Long> versions);
}
