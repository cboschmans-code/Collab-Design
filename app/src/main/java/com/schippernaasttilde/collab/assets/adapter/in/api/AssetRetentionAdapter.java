package com.schippernaasttilde.collab.assets.adapter.in.api;

import com.schippernaasttilde.collab.assets.AssetRetention;
import com.schippernaasttilde.collab.assets.application.port.in.RetainAssets;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class AssetRetentionAdapter implements AssetRetention {

  private final RetainAssets retention;

  AssetRetentionAdapter(RetainAssets retention) {
    this.retention = retention;
  }

  @Override
  public List<String> purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces) {
    return retention.purgeDeletedBefore(cutoff, skipWorkspaces);
  }

  @Override
  public int expireStaleUploads(Instant cutoff) {
    return retention.expireStaleUploads(cutoff);
  }
}
