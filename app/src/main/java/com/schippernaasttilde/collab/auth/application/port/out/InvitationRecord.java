package com.schippernaasttilde.collab.auth.application.port.out;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import java.time.Instant;
import java.util.UUID;

/** An invitation as stored. */
public record InvitationRecord(
    UUID id,
    UUID workspaceId,
    String email,
    WorkspaceRole role,
    UUID invitedBy,
    Instant expiresAt,
    Instant acceptedAt,
    Instant revokedAt,
    Instant createdAt,
    Instant updatedAt) {}
