package com.schippernaasttilde.collab.assets.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AssetQueries {

  /** What counts for the quota: everything that is not deleted. */
  long usedBytes(UUID workspaceId);

  /** Being scanned since before the given moment, the oldest first. */
  List<UUID> scanningSince(Instant before, int limit);

  /** Announced before the given moment and never completed, the oldest first. */
  List<UUID> pendingSince(Instant before, int limit);
}
