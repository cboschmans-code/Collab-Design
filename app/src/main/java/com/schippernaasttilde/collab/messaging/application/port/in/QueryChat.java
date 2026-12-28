package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.messaging.application.view.ChannelMemberView;
import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import com.schippernaasttilde.collab.messaging.application.view.MemberPosition;
import com.schippernaasttilde.collab.messaging.application.view.MessagePageView;
import com.schippernaasttilde.collab.messaging.application.view.MessageView;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.List;
import java.util.UUID;

@UseCase
public interface QueryChat {

  Either<MessagingFailure, List<ChannelView>> joinedChannels(UUID userId, UUID workspaceId);

  Either<MessagingFailure, List<ChannelView>> joinableChannels(UUID userId, UUID workspaceId);

  Either<MessagingFailure, ChannelView> channel(UUID userId, UUID channelId);

  /**
   * @param after null for the first page
   */
  Either<MessagingFailure, List<ChannelMemberView>> members(
      UUID userId, UUID channelId, MemberPosition after, int limit);

  Either<MessagingFailure, MessagePageView> messages(
      UUID userId, UUID channelId, Around around, UUID messageId, int limit);

  /** Also of a reply, whose thread a link does not always name. */
  Either<MessagingFailure, MessageView> message(UUID userId, UUID messageId);

  /**
   * @param after null for the first page
   */
  Either<MessagingFailure, List<MessageView>> replies(
      UUID userId, UUID rootId, UUID after, int limit);

  /** Which messages, seen from the given one. {@code LATEST} needs none. */
  enum Around {
    LATEST,
    BEFORE,
    AFTER,
    BOTH_SIDES
  }
}
