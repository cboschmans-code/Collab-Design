package com.schippernaasttilde.collab.auth;

import com.schippernaasttilde.collab.shared.domain.IntegrationEvent;
import java.time.Instant;
import java.util.UUID;
import org.springframework.modulith.events.Externalized;

@Externalized("collab.workspaces.v1::#{#this.workspaceId()}")
public record MemberAdded(
    UUID eventId,
    Instant occurredAt,
    UUID workspaceId,
    UUID userId,
    WorkspaceRole role,
    UUID actorId)
    implements IntegrationEvent {}
