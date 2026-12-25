package com.schippernaasttilde.collab.canvas;

import java.util.UUID;
import org.springframework.modulith.events.Externalized;

@Externalized("collab.canvas.v1::#{#this.documentId()}")
public record DocumentDeleted(UUID workspaceId, UUID documentId, UUID actorId) {}
