package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.messaging.application.view.MessageView;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.Collection;
import java.util.UUID;

@UseCase
public interface PostMessages {

  /** The same {@code clientId} returns the message that was already sent. */
  Either<MessagingFailure, MessageView> send(SendMessage command);

  Either<MessagingFailure, Void> edit(UUID userId, UUID messageId, String text);

  Either<MessagingFailure, Void> delete(UUID userId, UUID messageId);

  /**
   * @param threadRootId null when this is not a reply
   */
  record SendMessage(
      UUID userId,
      UUID channelId,
      UUID clientId,
      String text,
      UUID threadRootId,
      Collection<UUID> assetIds) {}
}
