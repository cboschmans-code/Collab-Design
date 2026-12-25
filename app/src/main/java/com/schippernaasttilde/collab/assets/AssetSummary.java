package com.schippernaasttilde.collab.assets;

import java.util.UUID;

public record AssetSummary(
    UUID id,
    UUID workspaceId,
    OwnerType ownerType,
    UUID ownerId,
    String fileName,
    String contentType,
    long sizeBytes,
    AssetStatus status,
    boolean hasThumbnail,
    Integer width,
    Integer height) {}
