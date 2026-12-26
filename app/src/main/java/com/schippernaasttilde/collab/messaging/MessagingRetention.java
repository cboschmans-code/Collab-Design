package com.schippernaasttilde.collab.messaging;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Each batch has its own transaction, so a run that stops halfway continues the next time. */
public interface MessagingRetention {

  /**
   * @return how many messages per workspace
   */
  Map<UUID, Integer> purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces);

  /**
   * Every channel and message of a workspace.
   *
   * @return how many messages
   */
  int purgeWorkspace(UUID workspaceId);
}
