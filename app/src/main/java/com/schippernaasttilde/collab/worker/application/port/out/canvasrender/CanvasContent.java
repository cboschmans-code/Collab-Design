package com.schippernaasttilde.collab.worker.application.port.out.canvasrender;

import java.util.Set;
import java.util.UUID;

/**
 * One stored version of a canvas.
 *
 * @param state the Yjs document, up to 20 MB
 * @param pictures the ids of files that it shows. Editors choose them, so they can be of any file
 */
public record CanvasContent(long version, byte[] state, Set<UUID> pictures) {}
