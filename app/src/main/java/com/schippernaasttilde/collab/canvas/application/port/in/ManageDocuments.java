package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.view.DocumentView;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

@UseCase
public interface ManageDocuments {

  Either<CanvasFailure, DocumentView> create(UUID userId, UUID workspaceId, String title);

  Either<CanvasFailure, Void> rename(UUID userId, UUID documentId, String title);

  /** Into a new document that the user owns. */
  Either<CanvasFailure, DocumentView> duplicate(UUID userId, UUID documentId);

  Either<CanvasFailure, Void> delete(UUID userId, UUID documentId);

  Either<CanvasFailure, Void> transferOwnership(UUID userId, UUID documentId, UUID newOwnerId);
}
