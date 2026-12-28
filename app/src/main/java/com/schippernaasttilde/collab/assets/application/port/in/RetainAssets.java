package com.schippernaasttilde.collab.assets.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** Backs the module API for the retention jobs of the worker. */
@UseCase
public interface RetainAssets {

  Map<UUID, Integer> purgeDeletedBefore(
      Instant cutoff, Set<UUID> skipWorkspaces, Consumer<List<String>> deleteObjects);

  int purgeWorkspace(UUID workspaceId, Consumer<List<String>> deleteObjects);

  int expireStaleUploads(Instant cutoff);
}
