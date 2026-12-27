package com.schippernaasttilde.collab.worker.application.port.out.canvasrender;

import java.util.UUID;

/** A canvas that changed, so it needs a new thumbnail. */
public record DueThumbnail(UUID workspaceId, UUID documentId) {}
