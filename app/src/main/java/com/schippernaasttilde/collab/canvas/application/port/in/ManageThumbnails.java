package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.view.SignedLink;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import io.vavr.control.Either;
import java.util.UUID;

public interface ManageThumbnails {

  Either<CanvasError, SignedLink> link(UUID userId, UUID documentId);

  /** From the worker. */
  void created(UUID documentId, long snapshotVersion, String objectKey);
}
