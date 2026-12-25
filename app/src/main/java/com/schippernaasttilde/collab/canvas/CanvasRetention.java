package com.schippernaasttilde.collab.canvas;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface CanvasRetention {

  /** Returns the object keys to delete from storage. */
  List<String> purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces);
}
