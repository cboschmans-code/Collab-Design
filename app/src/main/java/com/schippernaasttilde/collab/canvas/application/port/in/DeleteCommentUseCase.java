package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

@UseCase
public interface DeleteCommentUseCase {

  Either<CanvasFailure, Void> handle(DeleteComment command);

  record DeleteComment(UUID userId, UUID threadId, UUID commentId) {}
}
