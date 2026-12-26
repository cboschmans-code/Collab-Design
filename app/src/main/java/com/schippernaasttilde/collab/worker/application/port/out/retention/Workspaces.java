package com.schippernaasttilde.collab.worker.application.port.out.retention;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface Workspaces {

  Set<UUID> underLegalHold();

  /** Without those under legal hold. */
  List<UUID> deletedBefore(Instant cutoff);

  /** The workspace itself. Everything in it has to be gone. */
  void purge(UUID workspaceId);
}
