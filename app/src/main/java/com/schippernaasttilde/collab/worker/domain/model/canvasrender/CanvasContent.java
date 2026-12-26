package com.schippernaasttilde.collab.worker.domain.model.canvasrender;

import java.util.Set;
import java.util.UUID;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * One stored version of a canvas.
 *
 * @param state the Yjs document, up to 20 MB
 * @param pictures the ids of files that it shows. Editors choose them, so they can be of any file
 */
@ValueObject
public record CanvasContent(long version, byte[] state, Set<UUID> pictures) {}
