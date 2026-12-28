package com.schippernaasttilde.collab.worker.application.port.in.assetprocessing;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure;
import io.vavr.control.Either;
import java.time.Instant;
import java.util.UUID;

@UseCase
public interface ProcessAsset {

  /**
   * @param contentType what the browser said it is
   * @param uploadedBy null when unknown
   */
  record UploadedFile(
      UUID workspaceId,
      UUID assetId,
      UUID ownerId,
      String objectKey,
      String contentType,
      Owner owner,
      String fileName,
      UUID uploadedBy,
      Instant uploadedAt) {

    public enum Owner {
      CHANNEL,
      DOCUMENT,
      USER
    }
  }

  /** Scans the file, makes thumbnails and reports the result. Can be repeated. */
  Either<WorkerFailure, Void> process(UploadedFile file);

  /** Reports that there will be no result, so that nobody waits for it. */
  void giveUp(UploadedFile file);
}
