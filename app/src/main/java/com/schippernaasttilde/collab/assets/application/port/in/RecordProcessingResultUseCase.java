package com.schippernaasttilde.collab.assets.application.port.in;

import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure.InvalidField;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.List;
import java.util.UUID;

/** From the worker, which scans files and makes their thumbnails. */
@UseCase
public interface RecordProcessingResultUseCase {

  Either<AssetFailure, Void> handle(RecordProcessingResult command);

  /**
   * @param scanStatus CLEAN, INFECTED or FAILED
   * @param detectedContentType null when the content does not tell
   */
  record RecordProcessingResult(
      UUID assetId,
      String scanStatus,
      List<String> thumbnailKeys,
      Integer width,
      Integer height,
      String sha256,
      String detectedContentType) {

    public RecordProcessingResult {
      if (!Input.isText(scanStatus) || !areKeys(thumbnailKeys)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
      thumbnailKeys = List.copyOf(thumbnailKeys);
    }

    public static Validation<Seq<InvalidField>, RecordProcessingResult> validateThenCreate(
        UUID assetId,
        String scanStatus,
        List<String> thumbnailKeys,
        Integer width,
        Integer height,
        String sha256,
        String detectedContentType) {
      return Validation.combine(
              Input.text(scanStatus, InvalidField.SCAN_STATUS), keys(thumbnailKeys))
          .ap((validStatus, validKeys) ->
              new RecordProcessingResult(
                  assetId, validStatus, validKeys, width, height, sha256, detectedContentType));
    }

    private static Validation<InvalidField, List<String>> keys(List<String> raw) {
      return areKeys(raw) ? Validation.valid(raw) : Validation.invalid(InvalidField.THUMBNAIL_KEYS);
    }

    private static boolean areKeys(List<String> raw) {
      return raw != null && raw.stream().allMatch(Input::isText);
    }
  }
}
