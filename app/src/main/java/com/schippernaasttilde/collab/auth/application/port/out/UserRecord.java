package com.schippernaasttilde.collab.auth.application.port.out;

import java.time.Instant;
import java.util.UUID;

/**
 * A user as stored.
 *
 * @param status ACTIVE or DISABLED
 * @param version null until it is stored
 */
public record UserRecord(
    UUID id,
    String idpIssuer,
    String idpSubject,
    String email,
    boolean emailVerified,
    String displayName,
    UUID avatarAssetId,
    String timezone,
    String status,
    Instant lastLoginAt,
    Instant createdAt,
    Instant updatedAt,
    Long version) {}
