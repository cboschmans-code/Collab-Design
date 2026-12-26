package com.schippernaasttilde.collab.worker.application.port.in.assetprocessing;

import com.schippernaasttilde.collab.worker.domain.error.WorkerError;
import io.vavr.control.Either;
import java.util.UUID;

public interface ProcessAsset {

  /**
   * @param contentType what the browser said it is
   */
  record UploadedFile(
      UUID workspaceId, UUID assetId, UUID ownerId, String objectKey, String contentType) {}

  /** Scans the file, makes thumbnails and reports the result. Can be repeated. */
  Either<WorkerError, Void> process(UploadedFile file);

  /** Reports that there will be no result, so that nobody waits for it. */
  void giveUp(UploadedFile file);
}
