package com.schippernaasttilde.collab.worker.application.port.out.retention;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** What the other modules delete for us. Counts are per workspace. */
public interface ModuleRetention {

  Map<UUID, Integer> purgeMessages(Instant deletedBefore, Set<UUID> skipWorkspaces);

  Map<UUID, Integer> purgeFiles(
      Instant deletedBefore, Set<UUID> skipWorkspaces, Consumer<List<String>> deleteObjects);

  Map<UUID, Integer> purgeDocuments(
      Instant deletedBefore, Set<UUID> skipWorkspaces, Consumer<List<String>> deleteObjects);

  /**
   * @return how much of each kind
   */
  Map<String, Integer> purgeWorkspace(UUID workspaceId, Consumer<List<String>> deleteObjects);

  int expireStaleUploads(Instant announcedBefore);
}
