package com.schippernaasttilde.collab.canvas.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A snapshot as stored, without its bytes.
 *
 * @param kind AUTO or NAMED
 * @param name null for an automatic one, like namedBy
 */
public record SnapshotRecord(
    UUID documentId,
    long version,
    String kind,
    String name,
    UUID namedBy,
    List<UUID> editorIds,
    long stateBytes,
    Instant createdAt) {}
