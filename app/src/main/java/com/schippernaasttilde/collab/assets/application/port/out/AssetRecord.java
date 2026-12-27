package com.schippernaasttilde.collab.assets.application.port.out;

import com.schippernaasttilde.collab.assets.AssetStatus;
import com.schippernaasttilde.collab.assets.OwnerType;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * An asset as it is stored.
 *
 * @param scanStatus CLEAN, INFECTED or FAILED; null before the scan
 * @param version null until it is stored
 */
public record AssetRecord(
    UUID id,
    UUID workspaceId,
    OwnerType ownerType,
    UUID ownerId,
    UUID uploadedBy,
    String fileName,
    String contentType,
    long sizeBytes,
    String objectKey,
    AssetStatus status,
    String scanStatus,
    List<String> thumbnailKeys,
    Integer width,
    Integer height,
    String sha256,
    Instant deletedAt,
    Instant createdAt,
    Instant updatedAt,
    Long version) {}
