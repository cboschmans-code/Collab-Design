package com.schippernaasttilde.collab.messaging.adapter.in.api;

import com.schippernaasttilde.collab.assets.AssetAccessPolicy;
import com.schippernaasttilde.collab.assets.OwnerType;
import com.schippernaasttilde.collab.messaging.application.port.in.CheckChannelAccess;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Files in a channel: who can read it sees them, and who can post adds them. */
@Component
class ChannelAssetAccessPolicy implements AssetAccessPolicy {

  private final CheckChannelAccess access;

  ChannelAssetAccessPolicy(CheckChannelAccess access) {
    this.access = access;
  }

  @Override
  public OwnerType ownerType() {
    return OwnerType.CHANNEL;
  }

  @Override
  public boolean canRead(UUID userId, UUID ownerId) {
    return access.canRead(userId, ownerId);
  }

  @Override
  public boolean canUpload(UUID userId, UUID ownerId) {
    return access.canPost(userId, ownerId);
  }
}
