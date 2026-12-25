package com.schippernaasttilde.collab.canvas;

import java.util.UUID;
import org.springframework.modulith.events.Externalized;

@Externalized("collab.canvas.v1::#{#this.documentId()}")
public record ExportRequested(
    UUID workspaceId,
    UUID exportId,
    UUID documentId,
    long snapshotVersion,
    String format,
    UUID requestedBy) {}
