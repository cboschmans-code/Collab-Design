package com.schippernaasttilde.collab.assets.adapter.in.api;

import com.schippernaasttilde.collab.assets.AssetRetention;
import com.schippernaasttilde.collab.assets.application.port.in.RetainAssets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.stereotype.Component;

@Component
class AssetRetentionAdapter implements AssetRetention {

  private final RetainAssets retention;

  AssetRetentionAdapter(RetainAssets retention) {
    this.retention = retention;
  }

  @Override
  public Map<UUID, Integer> purgeDeletedBefore(
      Instant cutoff, Set<UUID> skipWorkspaces, Consumer<List<String>> deleteObjects) {
    return retention.purgeDeletedBefore(cutoff, skipWorkspaces, deleteObjects);
  }

  @Override
  public int purgeWorkspace(UUID workspaceId, Consumer<List<String>> deleteObjects) {
    return retention.purgeWorkspace(workspaceId, deleteObjects);
  }

  @Override
  public int expireStaleUploads(Instant cutoff) {
    return retention.expireStaleUploads(cutoff);
  }
}
