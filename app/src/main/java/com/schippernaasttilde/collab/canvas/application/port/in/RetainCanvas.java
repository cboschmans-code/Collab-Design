package com.schippernaasttilde.collab.canvas.application.port.in;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** Each batch has its own transaction, so a run that stops halfway continues the next time. */
public interface RetainCanvas {

  Map<UUID, Integer> purgeDeletedBefore(
      Instant cutoff, Set<UUID> skipWorkspaces, Consumer<List<String>> deleteObjects);

  int purgeWorkspace(UUID workspaceId, Consumer<List<String>> deleteObjects);

  /** Keeps fewer automatic snapshots the older they get. Nothing goes that is under legal hold. */
  int thinSnapshots();
}
