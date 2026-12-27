package com.schippernaasttilde.collab.assets.application.service;

import com.schippernaasttilde.collab.assets.domain.model.Asset;
import com.schippernaasttilde.collab.assets.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.assets.domain.repository.AssetRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;

/** Removes one batch for good, objects first: without the rows nobody would find them again. */
@Service
public class AssetPurge {

  private final AssetRepository assets;

  public AssetPurge(AssetRepository assets) {
    this.assets = assets;
  }

  @UseCaseTransaction
  public List<Asset> deletedBefore(
      Instant cutoff, Set<UUID> skipWorkspaces, int limit, Consumer<List<String>> deleteObjects) {
    return remove(assets.findDeletedBefore(cutoff, skipWorkspaces, limit), deleteObjects);
  }

  @UseCaseTransaction
  public List<Asset> ofWorkspace(
      UUID workspaceId, int limit, Consumer<List<String>> deleteObjects) {
    return remove(assets.findSharedIn(new WorkspaceId(workspaceId), limit), deleteObjects);
  }

  private List<Asset> remove(List<Asset> batch, Consumer<List<String>> deleteObjects) {
    if (!batch.isEmpty()) {
      deleteObjects.accept(batch.stream().flatMap(it -> it.allObjectKeys().stream()).toList());
      assets.deleteAll(batch);
    }
    return batch;
  }
}
