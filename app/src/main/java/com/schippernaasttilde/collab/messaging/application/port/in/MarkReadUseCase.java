package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

/** An older message than before changes nothing. */
@UseCase
public interface MarkReadUseCase {

  Either<MessagingFailure, Void> handle(MarkRead command);

  record MarkRead(UUID userId, UUID channelId, UUID lastReadMessageId) {}
}
