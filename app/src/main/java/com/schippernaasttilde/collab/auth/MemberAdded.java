package com.schippernaasttilde.collab.auth;

import java.util.UUID;
import org.springframework.modulith.events.Externalized;

@Externalized("collab.workspaces.v1::#{#this.workspaceId()}")
public record MemberAdded(UUID workspaceId, UUID userId, WorkspaceRole role, UUID actorId) {}
