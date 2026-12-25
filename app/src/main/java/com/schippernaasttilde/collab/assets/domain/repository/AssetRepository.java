package com.schippernaasttilde.collab.assets.domain.repository;

import com.schippernaasttilde.collab.assets.domain.model.Asset;
import com.schippernaasttilde.collab.assets.domain.model.AssetId;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jmolecules.ddd.annotation.Repository;

@Repository
public interface AssetRepository {

  Optional<Asset> findById(AssetId id);

  List<Asset> findAll(Collection<UUID> ids);

  /** The oldest first. */
  List<Asset> findDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces, int limit);

  void save(Asset asset);

  void deleteAll(List<Asset> assets);
}
