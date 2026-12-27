package com.schippernaasttilde.collab.worker.domain.model.canvasrender;

import java.util.UUID;
import org.jmolecules.ddd.annotation.ValueObject;

/** A canvas that changed, so it needs a new thumbnail. */
@ValueObject
public record DueThumbnail(UUID workspaceId, UUID documentId) {}
