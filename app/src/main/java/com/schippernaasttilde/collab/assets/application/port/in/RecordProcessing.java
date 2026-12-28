package com.schippernaasttilde.collab.assets.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.List;
import java.util.UUID;

@UseCase
public interface RecordProcessing {

  Either<AssetFailure, Void> applyResult(Processed command);

  /** Gives up on scans that take too long. */
  void failStuckScans();

  /**
   * @param scanStatus CLEAN, INFECTED or FAILED
   * @param detectedContentType null when the content does not tell
   */
  record Processed(
      UUID assetId,
      String scanStatus,
      List<String> thumbnailKeys,
      Integer width,
      Integer height,
      String sha256,
      String detectedContentType) {}
}
