package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.time.Instant;
import java.util.UUID;

/** Takes someone who left the workspace out of its channels. Can be repeated. */
@UseCase
public interface RemoveFromWorkspaceUseCase {

  Either<MessagingFailure, Void> handle(RemoveFromWorkspace command);

  record RemoveFromWorkspace(UUID userId, UUID workspaceId, Instant leftAt) {}
}
