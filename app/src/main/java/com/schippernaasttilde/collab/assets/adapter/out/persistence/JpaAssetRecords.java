package com.schippernaasttilde.collab.assets.adapter.out.persistence;

import com.schippernaasttilde.collab.assets.OwnerType;
import com.schippernaasttilde.collab.assets.application.port.out.AssetRecord;
import com.schippernaasttilde.collab.assets.application.port.out.AssetRecords;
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
class JpaAssetRecords implements AssetRecords {

  /** No workspace has this id. SQL does not allow an empty list. */
  private static final UUID NONE = new UUID(0, 0);

  private final JpaAssets assets;
  private final AssetMapper mapper;

  JpaAssetRecords(JpaAssets assets, AssetMapper mapper) {
    this.assets = assets;
    this.mapper = mapper;
  }

  @Override
  public Optional<AssetRecord> findById(UUID id) {
    return assets.findById(id).map(mapper::toRecord);
  }

  @Override
  public List<AssetRecord> findAll(Collection<UUID> ids) {
    return assets.findAllById(ids).stream().map(mapper::toRecord).toList();
  }

  @Override
  public List<AssetRecord> findDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces, int limit) {
    var skip = new LinkedHashSet<>(skipWorkspaces);
    skip.add(NONE);
    return assets.findDeletedBefore(cutoff, skip, Limit.of(limit)).stream()
        .map(mapper::toRecord)
        .toList();
  }

  @Override
  public List<AssetRecord> findSharedIn(UUID workspaceId, int limit) {
    return assets
        .findByWorkspaceIdAndOwnerTypeNot(workspaceId, OwnerType.USER, Limit.of(limit))
        .stream()
        .map(mapper::toRecord)
        .toList();
  }

  @Override
  public void save(AssetRecord asset) {
    assets.save(mapper.toEntity(asset));
  }

  @Override
  public void deleteAll(Collection<UUID> ids) {
    assets.deleteAllByIdInBatch(ids);
  }
}
