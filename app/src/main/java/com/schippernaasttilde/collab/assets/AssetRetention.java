package com.schippernaasttilde.collab.assets;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface AssetRetention {

  /** Returns the object keys to delete from storage. */
  List<String> purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces);

  int expireStaleUploads(Instant cutoff);
}
