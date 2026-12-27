package com.schippernaasttilde.collab.assets.application.port.out;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The table of assets. Application services use the AssetRepository of the domain instead. */
public interface AssetRecords {

  Optional<AssetRecord> findById(UUID id);

  List<AssetRecord> findAll(Collection<UUID> ids);

  /** The oldest first. */
  List<AssetRecord> findDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces, int limit);

  /** Files of channels and documents, so not the avatars. */
  List<AssetRecord> findSharedIn(UUID workspaceId, int limit);

  void save(AssetRecord asset);

  void deleteAll(Collection<UUID> ids);
}
