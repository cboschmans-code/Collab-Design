package com.schippernaasttilde.collab.assets.application.port.in;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Backs the module API for the retention jobs of the worker. */
public interface RetainAssets {

  List<String> purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces);

  int expireStaleUploads(Instant cutoff);
}
