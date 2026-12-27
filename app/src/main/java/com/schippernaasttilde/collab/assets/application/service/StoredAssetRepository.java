package com.schippernaasttilde.collab.assets.application.service;

import com.schippernaasttilde.collab.assets.application.port.out.AssetRecord;
import com.schippernaasttilde.collab.assets.application.port.out.AssetRecords;
import com.schippernaasttilde.collab.assets.domain.model.Asset;
import com.schippernaasttilde.collab.assets.domain.model.AssetId;
import com.schippernaasttilde.collab.assets.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.assets.domain.repository.AssetRepository;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Turns stored records into aggregates and back, so that adapters never see the domain. */
@Service
class StoredAssetRepository implements AssetRepository {

  private final AssetRecords records;

  StoredAssetRepository(AssetRecords records) {
    this.records = records;
  }

  @Override
  public Optional<Asset> findById(AssetId id) {
    return records.findById(id.value()).map(AssetRecordMapper::toDomain);
  }

  @Override
  public List<Asset> findAll(Collection<UUID> ids) {
    return toDomain(records.findAll(ids));
  }

  @Override
  public List<Asset> findDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces, int limit) {
    return toDomain(records.findDeletedBefore(cutoff, skipWorkspaces, limit));
  }

  @Override
  public List<Asset> findSharedIn(WorkspaceId workspaceId, int limit) {
    return toDomain(records.findSharedIn(workspaceId.value(), limit));
  }

  @Override
  public void save(Asset asset) {
    records.save(AssetRecordMapper.toRecord(asset));
  }

  @Override
  public void deleteAll(List<Asset> assets) {
    records.deleteAll(assets.stream().map(it -> it.id().value()).toList());
  }

  private List<Asset> toDomain(List<AssetRecord> stored) {
    return stored.stream().map(AssetRecordMapper::toDomain).toList();
  }
}
