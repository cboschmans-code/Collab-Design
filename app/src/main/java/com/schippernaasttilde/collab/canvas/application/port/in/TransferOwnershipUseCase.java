package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

@UseCase
public interface TransferOwnershipUseCase {

  Either<CanvasFailure, Void> handle(TransferOwnership command);

  record TransferOwnership(UUID userId, UUID documentId, UUID newOwnerId) {}
}
