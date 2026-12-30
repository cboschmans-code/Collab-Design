package com.schippernaasttilde.collab.worker.application.port.in.assetprocessing;

import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure.InvalidField;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.time.Instant;
import java.util.UUID;

/** Scans the file, makes thumbnails and reports the result. Can be repeated. */
@UseCase
public interface ProcessAssetUseCase {

  Either<WorkerFailure, Void> handle(ProcessAsset command);

  /**
   * @param contentType what the browser said it is
   * @param uploadedBy null when unknown
   */
  record ProcessAsset(
      UUID workspaceId,
      UUID assetId,
      UUID ownerId,
      String objectKey,
      String contentType,
      Owner owner,
      String fileName,
      UUID uploadedBy,
      Instant uploadedAt) {

    public ProcessAsset {
      if (!Input.isText(objectKey) || !Input.isText(fileName)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, ProcessAsset> validateThenCreate(
        UUID workspaceId,
        UUID assetId,
        UUID ownerId,
        String objectKey,
        String contentType,
        Owner owner,
        String fileName,
        UUID uploadedBy,
        Instant uploadedAt) {
      return Validation.combine(
              Input.text(objectKey, InvalidField.OBJECT_KEY),
              Input.text(fileName, InvalidField.FILE_NAME))
          .ap((validObjectKey, validFileName) ->
              new ProcessAsset(
                  workspaceId,
                  assetId,
                  ownerId,
                  validObjectKey,
                  contentType,
                  owner,
                  validFileName,
                  uploadedBy,
                  uploadedAt));
    }

    public enum Owner {
      CHANNEL,
      DOCUMENT,
      USER
    }
  }
}
