package com.schippernaasttilde.collab.assets;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface AssetsApi {

  /**
   * Attachable when every asset belongs to the workspace and owner, was uploaded by {@code userId}
   * and is {@link AssetStatus#READY}.
   */
  AttachmentCheck checkAttachable(
      UUID workspaceId, UUID userId, OwnerType ownerType, UUID ownerId, Collection<UUID> assetIds);

  List<AssetSummary> find(Collection<UUID> assetIds);
}
