package com.schippernaasttilde.collab.messaging.adapter.in.web;

import com.schippernaasttilde.collab.messaging.application.view.ChannelMemberView;
import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import com.schippernaasttilde.collab.messaging.application.view.MessageView;
import com.schippernaasttilde.collab.messaging.application.view.PresenceView;
import java.util.List;
import java.util.UUID;

/** From our views to the generated API models. */
final class ApiModels {

  private ApiModels() {}

  static List<UUID> orEmpty(List<UUID> ids) {
    return ids == null ? List.of() : ids;
  }

  static com.schippernaasttilde.contracts.messaging.model.Channel channel(ChannelView it) {
    return new com.schippernaasttilde.contracts.messaging.model.Channel(
            it.id(),
            it.workspaceId(),
            it.dm()
                ? com.schippernaasttilde.contracts.messaging.model.ChannelKind.DM
                : com.schippernaasttilde.contracts.messaging.model.ChannelKind.CHANNEL,
            com.schippernaasttilde.contracts.messaging.model.ChannelVisibility.valueOf(
                it.visibility().name()),
            it.archived(),
            it.memberCount())
        .name(it.name())
        .topic(it.topic())
        .lastMessageAt(it.lastMessageAt())
        .dmUserIds(it.dmUserIds())
        .membership(it.membership() == null ? null : membership(it.membership()));
  }

  private static com.schippernaasttilde.contracts.messaging.model.OwnMembership membership(
      ChannelView.Membership it) {
    return new com.schippernaasttilde.contracts.messaging.model.OwnMembership(
            role(it.role()), it.muted(), it.unreadCount(), it.mentionCount())
        .lastReadMessageId(it.lastReadMessageId());
  }

  private static com.schippernaasttilde.contracts.messaging.model.ChannelRole role(
      ChannelView.Role role) {
    return com.schippernaasttilde.contracts.messaging.model.ChannelRole.valueOf(role.name());
  }

  static com.schippernaasttilde.contracts.messaging.model.Presence presence(PresenceView it) {
    return new com.schippernaasttilde.contracts.messaging.model.Presence(
        it.userId(),
        com.schippernaasttilde.contracts.messaging.model.Presence.StatusEnum.valueOf(
            it.status().name()));
  }

  static com.schippernaasttilde.contracts.messaging.model.ChannelMember member(
      ChannelMemberView it) {
    return new com.schippernaasttilde.contracts.messaging.model.ChannelMember(
        it.userId(), role(it.role()), it.joinedAt());
  }

  static com.schippernaasttilde.contracts.messaging.model.Message message(MessageView it) {
    return new com.schippernaasttilde.contracts.messaging.model.Message(
            it.id(),
            it.channelId(),
            it.authorId(),
            it.clientId(),
            it.text(),
            it.mentions(),
            it.mentionsEveryone(),
            it.assetIds(),
            it.replyCount(),
            it.participantIds(),
            it.reactions().stream().map(ApiModels::reaction).toList(),
            it.deleted(),
            it.createdAt())
        .threadRootId(it.threadRootId())
        .lastReplyAt(it.lastReplyAt())
        .editedAt(it.editedAt());
  }

  private static com.schippernaasttilde.contracts.messaging.model.Reaction reaction(
      MessageView.ReactionView it) {
    return new com.schippernaasttilde.contracts.messaging.model.Reaction(
        it.emoji(), it.count(), it.userIds(), it.mine());
  }
}
