package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

/** Also opens a thread again. */
@UseCase
public interface ResolveThreadUseCase {

  Either<CanvasFailure, Void> handle(ResolveThread command);

  record ResolveThread(UUID userId, UUID threadId, boolean resolved) {}
}
