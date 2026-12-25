package com.schippernaasttilde.collab.auth.application.view;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import java.time.Instant;
import java.util.UUID;

public record InvitationView(
    UUID id, String email, WorkspaceRole role, UUID invitedBy, Instant expiresAt) {}
