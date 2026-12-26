package com.schippernaasttilde.collab.canvas.application.view;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * @param name null for an automatic snapshot
 */
public record VersionView(
    long version,
    String name,
    UUID namedBy,
    List<UUID> editorIds,
    long sizeBytes,
    Instant createdAt) {}
