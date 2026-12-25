package com.schippernaasttilde.collab.assets;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface AssetRetention {

  /**
   * Forgets at most 1,000 assets and returns their object keys, to delete from storage. Repeat it
   * until the list is empty. Keys that end in .webp are in the thumbnails bucket.
   */
  List<String> purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces);

  /** For uploads that were announced before the cutoff and never completed. */
  int expireStaleUploads(Instant cutoff);
}
