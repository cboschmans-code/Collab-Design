package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.view.SignedLink;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

@UseCase
public interface ManageThumbnails {

  Either<CanvasFailure, SignedLink> link(UUID userId, UUID documentId);

  /** From the worker. */
  void created(UUID documentId, long snapshotVersion, String objectKey);
}
