package com.schippernaasttilde.collab.messaging.application.port.in;

import io.vavr.control.Either;
import java.util.UUID;

public interface TrackReading {

  /** An older message than before changes nothing. */
  Either<MessagingFailure, Void> markRead(UUID userId, UUID channelId, UUID lastReadMessageId);
}
