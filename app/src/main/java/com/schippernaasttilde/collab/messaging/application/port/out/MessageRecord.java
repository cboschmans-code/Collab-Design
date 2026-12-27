package com.schippernaasttilde.collab.messaging.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A message as stored. The version is null until then. */
public record MessageRecord(
    UUID id,
    UUID workspaceId,
    UUID channelId,
    UUID threadRootId,
    UUID authorId,
    UUID clientId,
    String text,
    List<UUID> mentions,
    boolean mentionsEveryone,
    List<UUID> assetIds,
    Instant editedAt,
    Instant deletedAt,
    Instant createdAt,
    Instant updatedAt,
    Long version) {}
