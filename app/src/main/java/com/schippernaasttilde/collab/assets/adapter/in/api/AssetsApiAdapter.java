package com.schippernaasttilde.collab.assets.adapter.in.api;

import com.schippernaasttilde.collab.assets.AssetSummary;
import com.schippernaasttilde.collab.assets.AssetsApi;
import com.schippernaasttilde.collab.assets.AttachmentCheck;
import com.schippernaasttilde.collab.assets.OwnerType;
import com.schippernaasttilde.collab.assets.application.port.in.CheckAttachments;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class AssetsApiAdapter implements AssetsApi {

  private final CheckAttachments attachments;

  AssetsApiAdapter(CheckAttachments attachments) {
    this.attachments = attachments;
  }

  @Override
  public AttachmentCheck checkAttachable(
      UUID workspaceId, UUID userId, OwnerType ownerType, UUID ownerId, Collection<UUID> assetIds) {
    return attachments.checkAttachable(workspaceId, userId, ownerType, ownerId, assetIds);
  }

  @Override
  public List<AssetSummary> find(Collection<UUID> assetIds) {
    return attachments.find(assetIds);
  }
}
