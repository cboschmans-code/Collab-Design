package com.schippernaasttilde.collab.assets.application.service;

import com.schippernaasttilde.collab.assets.AssetStatus;
import com.schippernaasttilde.collab.assets.AssetSummary;
import com.schippernaasttilde.collab.assets.OwnerType;
import com.schippernaasttilde.collab.assets.application.port.out.OwnerAccess;
import com.schippernaasttilde.collab.assets.application.view.AssetView;
import com.schippernaasttilde.collab.assets.domain.model.Asset;
import com.schippernaasttilde.collab.assets.domain.model.Owner;
import com.schippernaasttilde.collab.assets.domain.model.OwnerKind;
import java.util.UUID;

/** From the domain to the types of the module API. */
final class AssetViews {

  private AssetViews() {}

  static AssetView view(Asset asset) {
    var it = asset.state();
    return new AssetView(
        it.id(),
        it.workspaceId(),
        OwnerType.valueOf(it.ownerType().name()),
        it.ownerId(),
        it.uploadedBy(),
        it.fileName(),
        it.contentType(),
        it.sizeBytes(),
        AssetStatus.valueOf(it.status().name()),
        !it.thumbnailKeys().isEmpty(),
        it.width(),
        it.height(),
        it.createdAt());
  }

  static AssetSummary summary(Asset asset) {
    var it = view(asset);
    return new AssetSummary(
        it.id(),
        it.workspaceId(),
        it.ownerType(),
        it.ownerId(),
        it.fileName(),
        it.contentType(),
        it.sizeBytes(),
        it.status(),
        it.hasThumbnail(),
        it.width(),
        it.height());
  }

  static boolean canRead(OwnerAccess access, UUID userId, Owner owner) {
    return access.canRead(userId, OwnerType.valueOf(owner.kind().name()), owner.id());
  }

  static Owner owner(OwnerType type, UUID id) {
    return new Owner(OwnerKind.valueOf(type.name()), id);
  }
}
