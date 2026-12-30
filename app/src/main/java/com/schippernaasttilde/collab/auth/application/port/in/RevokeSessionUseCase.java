package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

/** Signs another browser of the user out. */
@UseCase
public interface RevokeSessionUseCase {

  Either<AuthFailure, Void> handle(RevokeSession command);

  record RevokeSession(UUID userId, UUID sessionId) {}
}
