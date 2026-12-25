package com.schippernaasttilde.collab.auth;

import java.util.UUID;
import org.springframework.modulith.events.Externalized;

@Externalized("collab.workspaces.v1::#{#this.workspaceId()}")
public record WorkspaceDeleted(UUID workspaceId, UUID actorId) {}
