package com.schippernaasttilde.collab.assets.adapter.out.persistence;

import com.schippernaasttilde.collab.assets.domain.model.Asset;
import com.schippernaasttilde.collab.assets.domain.model.AssetId;
import com.schippernaasttilde.collab.assets.domain.model.OwnerKind;
import com.schippernaasttilde.collab.assets.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.assets.domain.repository.AssetRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;

@Component
class AssetRepositoryAdapter implements AssetRepository {

  /** No workspace has this id. SQL does not allow an empty list. */
  private static final UUID NONE = new UUID(0, 0);

  private final JpaAssets assets;
  private final AssetMapper mapper;

  AssetRepositoryAdapter(JpaAssets assets, AssetMapper mapper) {
    this.assets = assets;
    this.mapper = mapper;
  }

  @Override
  public Optional<Asset> findById(AssetId id) {
    return assets.findById(id.value()).map(this::toDomain);
  }

  @Override
  public List<Asset> findAll(Collection<UUID> ids) {
    return assets.findAllById(ids).stream().map(this::toDomain).toList();
  }

  @Override
  public List<Asset> findDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces, int limit) {
    var skip = new LinkedHashSet<>(skipWorkspaces);
    skip.add(NONE);
    return assets.findDeletedBefore(cutoff, skip, Limit.of(limit)).stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  public List<Asset> findSharedIn(WorkspaceId workspaceId, int limit) {
    return assets
        .findByWorkspaceIdAndOwnerTypeNot(workspaceId.value(), OwnerKind.USER, Limit.of(limit))
        .stream()
        .map(this::toDomain)
        .toList();
  }

  @Override
  public void save(Asset asset) {
    assets.save(mapper.toEntity(asset.state()));
  }

  @Override
  public void deleteAll(List<Asset> deleted) {
    assets.deleteAllByIdInBatch(deleted.stream().map(it -> it.id().value()).toList());
  }

  private Asset toDomain(AssetEntity entity) {
    return Asset.restore(mapper.toState(entity));
  }
}
