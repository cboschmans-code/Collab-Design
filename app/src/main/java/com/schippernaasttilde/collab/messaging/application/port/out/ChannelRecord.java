package com.schippernaasttilde.collab.messaging.application.port.out;

import com.schippernaasttilde.collab.messaging.ChannelVisibility;
import java.time.Instant;
import java.util.UUID;

/**
 * A channel or DM as stored.
 *
 * @param kind CHANNEL or DM
 * @param version null until it is stored
 */
public record ChannelRecord(
    UUID id,
    UUID workspaceId,
    String kind,
    String name,
    String topic,
    ChannelVisibility visibility,
    String dmKey,
    UUID createdBy,
    Instant archivedAt,
    Instant createdAt,
    Instant updatedAt,
    Long version) {}
