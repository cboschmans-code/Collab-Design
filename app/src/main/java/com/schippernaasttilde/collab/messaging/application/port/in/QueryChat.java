package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.messaging.application.view.ChannelMemberView;
import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import com.schippernaasttilde.collab.messaging.application.view.MemberPosition;
import com.schippernaasttilde.collab.messaging.application.view.MessagePageView;
import com.schippernaasttilde.collab.messaging.application.view.MessageView;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import io.vavr.control.Either;
import java.util.List;
import java.util.UUID;

public interface QueryChat {

  Either<MessagingError, List<ChannelView>> joinedChannels(UUID userId, UUID workspaceId);

  Either<MessagingError, List<ChannelView>> joinableChannels(UUID userId, UUID workspaceId);

  Either<MessagingError, ChannelView> channel(UUID userId, UUID channelId);

  /**
   * @param after null for the first page
   */
  Either<MessagingError, List<ChannelMemberView>> members(
      UUID userId, UUID channelId, MemberPosition after, int limit);

  Either<MessagingError, MessagePageView> messages(
      UUID userId, UUID channelId, Around around, UUID messageId, int limit);

  /** Also of a reply, whose thread a link does not always name. */
  Either<MessagingError, MessageView> message(UUID userId, UUID messageId);

  /**
   * @param after null for the first page
   */
  Either<MessagingError, List<MessageView>> replies(
      UUID userId, UUID rootId, UUID after, int limit);

  /** Which messages, seen from the given one. {@code LATEST} needs none. */
  enum Around {
    LATEST,
    BEFORE,
    AFTER,
    BOTH_SIDES
  }
}
