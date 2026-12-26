package com.schippernaasttilde.collab.canvas;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** Works like the retention APIs of the assets and messaging modules. */
public interface CanvasRetention {

  /**
   * @param deleteObjects removes objects from storage. Call it before the rows go.
   * @return how many documents per workspace
   */
  Map<UUID, Integer> purgeDeletedBefore(
      Instant cutoff, Set<UUID> skipWorkspaces, Consumer<List<String>> deleteObjects);

  /**
   * @return how many documents
   */
  int purgeWorkspace(UUID workspaceId, Consumer<List<String>> deleteObjects);
}
