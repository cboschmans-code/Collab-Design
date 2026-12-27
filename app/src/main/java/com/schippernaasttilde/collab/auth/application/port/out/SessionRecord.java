package com.schippernaasttilde.collab.auth.application.port.out;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * A session as stored. The tokens are encrypted.
 *
 * @param retired when each replaced token was replaced, by its hash
 * @param version the one that was read, 0 for a new session
 */
public record SessionRecord(
    UUID id,
    UUID userId,
    String userAgent,
    String identitySession,
    String identityToken,
    Instant identityCheckedAt,
    String currentHash,
    String currentToken,
    Map<String, Instant> retired,
    Instant createdAt,
    Instant lastUsedAt,
    long version) {}
