package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Backs the module API for the retention jobs of the worker. */
@UseCase
public interface RetainWorkspaces {

  Set<UUID> underLegalHold();

  List<UUID> deletedBefore(Instant cutoff);

  void purge(UUID workspaceId);
}
