package com.schippernaasttilde.collab.messaging.application.port.in;

import io.vavr.control.Either;
import java.util.UUID;

/** Both can be repeated. */
public interface React {

  Either<MessagingFailure, Void> addReaction(UUID userId, UUID messageId, String emoji);

  Either<MessagingFailure, Void> removeReaction(UUID userId, UUID messageId, String emoji);
}
