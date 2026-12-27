package com.schippernaasttilde.collab.worker.application.port.out.assetprocessing;

import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.Thumbnailer.Size;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The result, as the assets module hears it.
 *
 * @param size only for images
 */
public record ProcessedAsset(
    UUID workspaceId,
    UUID assetId,
    UUID ownerId,
    Outcome outcome,
    List<String> thumbnailKeys,
    Optional<Size> size,
    Optional<String> sha256,
    Optional<String> contentType) {

  public enum Outcome {
    CLEAN,
    INFECTED,
    FAILED
  }
}
