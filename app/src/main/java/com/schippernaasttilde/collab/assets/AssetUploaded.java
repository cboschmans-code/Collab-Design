package com.schippernaasttilde.collab.assets;

import java.util.UUID;
import org.springframework.modulith.events.Externalized;

@Externalized("collab.assets.v1::#{#this.assetId()}")
public record AssetUploaded(
    UUID workspaceId,
    UUID assetId,
    OwnerType ownerType,
    UUID ownerId,
    String objectKey,
    String fileName,
    String contentType,
    long sizeBytes,
    UUID uploadedBy) {}
