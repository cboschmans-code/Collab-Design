package com.schippernaasttilde.collab.worker.domain.model.canvasrender;

import java.util.UUID;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * A file that a canvas shows.
 *
 * @param thumbnailKey null when there is none
 */
@ValueObject
public record Picture(
    UUID assetId, String objectKey, String contentType, long sizeBytes, String thumbnailKey) {}
