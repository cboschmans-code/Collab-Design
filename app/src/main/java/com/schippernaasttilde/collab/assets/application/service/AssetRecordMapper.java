package com.schippernaasttilde.collab.assets.application.service;

import com.schippernaasttilde.collab.assets.AssetStatus;
import com.schippernaasttilde.collab.assets.OwnerType;
import com.schippernaasttilde.collab.assets.application.port.out.AssetRecord;
import com.schippernaasttilde.collab.assets.domain.model.Asset;
import com.schippernaasttilde.collab.assets.domain.model.OwnerKind;
import com.schippernaasttilde.collab.assets.domain.model.ScanStatus;
import com.schippernaasttilde.collab.assets.domain.model.Status;

/** Between an aggregate and its stored record. Written by hand: this layer uses no MapStruct. */
final class AssetRecordMapper {

  private AssetRecordMapper() {}

  static AssetRecord toRecord(Asset asset) {
    var state = asset.state();
    return new AssetRecord(
        state.id(),
        state.workspaceId(),
        OwnerType.valueOf(state.ownerType().name()),
        state.ownerId(),
        state.uploadedBy(),
        state.fileName(),
        state.contentType(),
        state.sizeBytes(),
        state.objectKey(),
        AssetStatus.valueOf(state.status().name()),
        state.scanStatus() == null ? null : state.scanStatus().name(),
        state.thumbnailKeys(),
        state.width(),
        state.height(),
        state.sha256(),
        state.deletedAt(),
        state.createdAt(),
        state.updatedAt(),
        state.version());
  }

  static Asset toDomain(AssetRecord stored) {
    return Asset.restore(
        new Asset.State(
            stored.id(),
            stored.workspaceId(),
            OwnerKind.valueOf(stored.ownerType().name()),
            stored.ownerId(),
            stored.uploadedBy(),
            stored.fileName(),
            stored.contentType(),
            stored.sizeBytes(),
            stored.objectKey(),
            Status.valueOf(stored.status().name()),
            stored.scanStatus() == null ? null : ScanStatus.valueOf(stored.scanStatus()),
            stored.thumbnailKeys(),
            stored.width(),
            stored.height(),
            stored.sha256(),
            stored.deletedAt(),
            stored.createdAt(),
            stored.updatedAt(),
            stored.version()));
  }
}
