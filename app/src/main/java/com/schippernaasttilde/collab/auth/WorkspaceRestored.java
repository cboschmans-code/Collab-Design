package com.schippernaasttilde.collab.auth;

import com.schippernaasttilde.collab.shared.domain.IntegrationEvent;
import java.time.Instant;
import java.util.UUID;

/** Stays inside the app: nothing in the worker has to change for it. */
public record WorkspaceRestored(UUID eventId, Instant occurredAt, UUID workspaceId, UUID actorId)
    implements IntegrationEvent {}
