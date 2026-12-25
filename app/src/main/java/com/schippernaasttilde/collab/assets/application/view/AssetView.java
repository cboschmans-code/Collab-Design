package com.schippernaasttilde.collab.assets.application.view;

import com.schippernaasttilde.collab.assets.AssetStatus;
import com.schippernaasttilde.collab.assets.OwnerType;
import java.time.Instant;
import java.util.UUID;

public record AssetView(
    UUID id,
    UUID workspaceId,
    OwnerType ownerType,
    UUID ownerId,
    UUID uploadedBy,
    String fileName,
    String contentType,
    long sizeBytes,
    AssetStatus status,
    boolean hasThumbnail,
    Integer width,
    Integer height,
    Instant createdAt) {}
