package com.schippernaasttilde.collab.worker.application.port.out.canvasrender;

import java.util.UUID;

/**
 * A file that a canvas shows.
 *
 * @param thumbnailKey null when there is none
 */
public record Picture(
    UUID assetId, String objectKey, String contentType, long sizeBytes, String thumbnailKey) {}
