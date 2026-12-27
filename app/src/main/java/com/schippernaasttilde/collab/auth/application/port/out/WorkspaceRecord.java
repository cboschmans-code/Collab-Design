package com.schippernaasttilde.collab.auth.application.port.out;

import java.time.Instant;
import java.util.UUID;

/** A workspace as stored. The version is null until then. */
public record WorkspaceRecord(
    UUID id,
    String name,
    String slug,
    UUID createdBy,
    boolean legalHold,
    String legalHoldReason,
    UUID legalHoldSetBy,
    Instant legalHoldSetAt,
    Instant deletedAt,
    Instant createdAt,
    Instant updatedAt,
    Long version) {}
