package com.schippernaasttilde.collab.messaging.application.view;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** What connected clients hear at once. Each one is a type in the event envelope, see the doc. */
public sealed interface LiveEvent {

  record MessageCreated(MessageView message) implements LiveEvent {}

  record MessageEdited(UUID messageId, UUID channelId, String text, Instant editedAt)
      implements LiveEvent {}

  record MessageDeleted(UUID messageId, UUID channelId) implements LiveEvent {}

  /**
   * @param userIds the first 20
   */
  record ReactionChanged(UUID messageId, String emoji, int count, List<UUID> userIds)
      implements LiveEvent {}

  /**
   * @param participantIds the first 5
   */
  record ThreadUpdated(UUID rootId, int replyCount, Instant lastReplyAt, List<UUID> participantIds)
      implements LiveEvent {}

  record Typing(UUID channelId, UUID userId) implements LiveEvent {}

  /**
   * @param channel without anyone's membership
   */
  record ChannelUpdated(ChannelView channel) implements LiveEvent {}

  record MemberJoined(UUID channelId, UUID userId) implements LiveEvent {}

  record MemberLeft(UUID channelId, UUID userId) implements LiveEvent {}

  record UnreadChanged(UUID channelId, int unreadCount, int mentionCount) implements LiveEvent {}

  record MuteChanged(UUID channelId, boolean muted) implements LiveEvent {}

  record PresenceChanged(UUID userId, PresenceView.Status status) implements LiveEvent {}

  record WorkspaceDeleted(UUID workspaceId) implements LiveEvent {}

  record WorkspaceRestored(UUID workspaceId) implements LiveEvent {}

  /** One of the two is null. */
  record AccessRevoked(UUID channelId, UUID workspaceId) implements LiveEvent {}
}
