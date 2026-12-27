package com.schippernaasttilde.collab.auth.application.port.out;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import java.time.Instant;
import java.util.UUID;

/** A membership as stored. */
public record MembershipRecord(
    UUID workspaceId, UUID userId, WorkspaceRole role, UUID invitedBy, Instant joinedAt) {}
