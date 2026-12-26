package com.schippernaasttilde.collab.auth;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** For the retention jobs of the worker. */
public interface WorkspaceRetention {

  /** Nothing in these may be purged. */
  Set<UUID> underLegalHold();

  /** Deleted by their owner before the cutoff, and not under legal hold. */
  List<UUID> deletedBefore(Instant cutoff);

  /**
   * Forgets a deleted workspace with its members, invitations and audit log. Call it last: until
   * then the next run finds the workspace again.
   */
  void purge(UUID workspaceId);
}
