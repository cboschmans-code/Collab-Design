package com.schippernaasttilde.collab.canvas.application.port.out;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * A document as stored, without its content.
 *
 * @param projectionStatus OK or INVALID
 * @param version null until it is stored
 */
public record DocumentRecord(
    UUID id,
    UUID workspaceId,
    String title,
    UUID ownerId,
    Set<GrantRecord> grants,
    long currentSnapshotVersion,
    long stateBytes,
    String projectionStatus,
    Instant lastEditedAt,
    String thumbnailKey,
    Instant deletedAt,
    Instant createdAt,
    Instant updatedAt,
    Long version) {}
