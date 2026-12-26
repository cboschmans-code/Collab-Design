package com.schippernaasttilde.collab.assets;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** Each batch has its own transaction, so a run that stops halfway continues the next time. */
public interface AssetRetention {

  /**
   * Forgets files that were deleted before the cutoff.
   *
   * @param deleteObjects removes objects from storage, and may get the same keys again. Called
   *     before the rows go, so a failure leaves nothing behind. Keys that end in .webp are in the
   *     thumbnails bucket.
   * @return how many files per workspace
   */
  Map<UUID, Integer> purgeDeletedBefore(
      Instant cutoff, Set<UUID> skipWorkspaces, Consumer<List<String>> deleteObjects);

  /** Every file of a workspace, except avatars: those belong to people, who may still be here. */
  int purgeWorkspace(UUID workspaceId, Consumer<List<String>> deleteObjects);

  /** For uploads that were announced before the cutoff and never completed. */
  int expireStaleUploads(Instant cutoff);
}
