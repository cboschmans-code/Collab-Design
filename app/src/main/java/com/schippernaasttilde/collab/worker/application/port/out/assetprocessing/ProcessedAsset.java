package com.schippernaasttilde.collab.worker.domain.model.assetprocessing;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * The result, as the assets module hears it.
 *
 * @param size only for images
 */
@ValueObject
public record ProcessedAsset(
    UUID workspaceId,
    UUID assetId,
    UUID ownerId,
    Outcome outcome,
    List<String> thumbnailKeys,
    Optional<ImageSize> size,
    Optional<String> sha256,
    Optional<String> contentType) {

  public enum Outcome {
    CLEAN,
    INFECTED,
    FAILED
  }
}
