package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import io.vavr.control.Either;
import java.util.UUID;

/** Both can be repeated. */
public interface React {

  Either<MessagingError, Void> addReaction(UUID userId, UUID messageId, String emoji);

  Either<MessagingError, Void> removeReaction(UUID userId, UUID messageId, String emoji);
}
