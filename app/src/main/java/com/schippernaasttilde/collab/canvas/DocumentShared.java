package com.schippernaasttilde.collab.canvas;

import java.util.List;
import java.util.UUID;
import org.springframework.modulith.events.Externalized;

@Externalized("collab.canvas.v1::#{#this.documentId()}")
public record DocumentShared(
    UUID workspaceId,
    UUID documentId,
    String title,
    UUID sharedBy,
    List<UUID> newUserIds,
    String role) {}
