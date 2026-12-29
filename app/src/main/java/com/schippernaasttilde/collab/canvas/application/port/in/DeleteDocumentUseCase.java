package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

@UseCase
public interface DeleteDocumentUseCase {

  Either<CanvasFailure, Void> handle(DeleteDocument command);

  record DeleteDocument(UUID userId, UUID documentId) {}
}
