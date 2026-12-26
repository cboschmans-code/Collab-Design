package com.schippernaasttilde.collab.auth.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface WorkspacePurge {

  Set<UUID> underLegalHold();

  List<UUID> deletedBefore(Instant cutoff);

  /** Does nothing when the workspace is not deleted, or under legal hold. */
  void purge(UUID workspaceId);
}
