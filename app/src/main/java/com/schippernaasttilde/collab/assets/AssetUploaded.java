package com.schippernaasttilde.collab.assets;

import com.schippernaasttilde.collab.shared.domain.IntegrationEvent;
import java.time.Instant;
import java.util.UUID;
import org.springframework.modulith.events.Externalized;

@Externalized("collab.assets.v1::#{#this.assetId()}")
public record AssetUploaded(
    UUID eventId,
    Instant occurredAt,
    UUID workspaceId,
    UUID assetId,
    OwnerType ownerType,
    UUID ownerId,
    String objectKey,
    String fileName,
    String contentType,
    long sizeBytes,
    UUID uploadedBy)
    implements IntegrationEvent {}
