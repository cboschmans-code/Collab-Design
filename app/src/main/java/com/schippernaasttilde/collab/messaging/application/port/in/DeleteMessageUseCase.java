package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

@UseCase
public interface DeleteMessageUseCase {

  Either<MessagingFailure, Void> handle(DeleteMessage command);

  record DeleteMessage(UUID userId, UUID messageId) {}
}
