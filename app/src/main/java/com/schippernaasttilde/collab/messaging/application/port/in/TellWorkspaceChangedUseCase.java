package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

/**
 * Tells everyone who was in a workspace that it was deleted or restored: whichever it is by now.
 * Can be repeated.
 */
@UseCase
public interface TellWorkspaceChangedUseCase {

  Either<MessagingFailure, Void> handle(TellWorkspaceChanged command);

  record TellWorkspaceChanged(UUID workspaceId) {}
}
