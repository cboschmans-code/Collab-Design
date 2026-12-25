package com.schippernaasttilde.collab.canvas;

import java.util.List;
import java.util.UUID;
import org.springframework.modulith.events.Externalized;

@Externalized("collab.canvas.v1::#{#this.documentId()}")
public record CanvasUpdated(
    UUID workspaceId,
    UUID documentId,
    String title,
    long snapshotVersion,
    String plainText,
    List<UUID> editorIds) {}
