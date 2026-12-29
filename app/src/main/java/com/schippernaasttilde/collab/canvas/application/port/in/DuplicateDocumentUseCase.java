package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.view.DocumentView;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

/** Into a new document that the user owns. */
@UseCase
public interface DuplicateDocumentUseCase {

  Either<CanvasFailure, DocumentView> handle(DuplicateDocument command);

  record DuplicateDocument(UUID userId, UUID documentId) {}
}
