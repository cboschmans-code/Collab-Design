package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.view.DocumentView;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import io.vavr.control.Either;
import java.util.UUID;

public interface ManageDocuments {

  Either<CanvasError, DocumentView> create(UUID userId, UUID workspaceId, String title);

  Either<CanvasError, Void> rename(UUID userId, UUID documentId, String title);

  /** Into a new document that the user owns. */
  Either<CanvasError, DocumentView> duplicate(UUID userId, UUID documentId);

  Either<CanvasError, Void> delete(UUID userId, UUID documentId);

  Either<CanvasError, Void> transferOwnership(UUID userId, UUID documentId, UUID newOwnerId);
}
