package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

@UseCase
public interface TrackReading {

  /** An older message than before changes nothing. */
  Either<MessagingFailure, Void> markRead(MarkRead command);

  record MarkRead(UUID userId, UUID channelId, UUID lastReadMessageId) {}
}
