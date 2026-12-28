package com.schippernaasttilde.collab.assets.application.service;

import com.schippernaasttilde.collab.assets.AssetSummary;
import com.schippernaasttilde.collab.assets.AttachmentCheck;
import com.schippernaasttilde.collab.assets.OwnerType;
import com.schippernaasttilde.collab.assets.application.port.in.CheckAttachments;
import com.schippernaasttilde.collab.assets.domain.repository.AssetRepository;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
class CheckAttachmentsHandler implements CheckAttachments {

  private final AssetRepository assets;

  CheckAttachmentsHandler(AssetRepository assets) {
    this.assets = assets;
  }

  @Override
  public AttachmentCheck checkAttachable(
      UUID workspaceId, UUID userId, OwnerType ownerType, UUID ownerId, Collection<UUID> assetIds) {
    var refused = new LinkedHashSet<>(assetIds);
    var owner = AssetViews.owner(ownerType, ownerId);
    for (var asset : assets.findAll(assetIds)) {
      if (asset.workspaceId().value().equals(workspaceId)
          && asset.owner().equals(owner)
          && asset.uploadedBy().value().equals(userId)
          && asset.isDownloadable()) {
        refused.remove(asset.id().value());
      }
    }
    return refused.isEmpty()
        ? new AttachmentCheck.Attachable()
        : new AttachmentCheck.NotAttachable(refused);
  }

  @Override
  public List<AssetSummary> find(Collection<UUID> assetIds) {
    return assets.findAll(assetIds).stream().map(AssetViews::summary).toList();
  }
}
