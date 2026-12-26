package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.QueryChat;
import com.schippernaasttilde.collab.messaging.application.port.out.ChatQueries;
import com.schippernaasttilde.collab.messaging.application.port.out.WorkspaceMembership;
import com.schippernaasttilde.collab.messaging.application.view.ChannelMemberView;
import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import com.schippernaasttilde.collab.messaging.application.view.MemberPosition;
import com.schippernaasttilde.collab.messaging.application.view.MessagePageView;
import com.schippernaasttilde.collab.messaging.application.view.MessageView;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.WorkspaceNotFound;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceRole;
import io.vavr.control.Either;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class ChatQueryService implements QueryChat {

  private final ChatQueries queries;
  private final ChannelGate gate;
  private final WorkspaceMembership workspaces;

  public ChatQueryService(ChatQueries queries, ChannelGate gate, WorkspaceMembership workspaces) {
    this.queries = queries;
    this.gate = gate;
    this.workspaces = workspaces;
  }

  @Override
  public Either<MessagingError, List<ChannelView>> joinedChannels(UUID userId, UUID workspaceId) {
    return role(userId, workspaceId).map(role -> queries.joinedChannels(userId, workspaceId));
  }

  @Override
  public Either<MessagingError, List<ChannelView>> joinableChannels(UUID userId, UUID workspaceId) {
    return role(userId, workspaceId)
        .map(role ->
            role == WorkspaceRole.GUEST
                ? List.of()
                : queries.joinableChannels(userId, workspaceId));
  }

  private Either<MessagingError, WorkspaceRole> role(UUID userId, UUID workspaceId) {
    return workspaces
        .roleOf(new UserId(userId), new WorkspaceId(workspaceId))
        .<Either<MessagingError, WorkspaceRole>>map(Either::right)
        .orElseGet(() -> Either.left(new WorkspaceNotFound()));
  }

  @Override
  public Either<MessagingError, ChannelView> channel(UUID userId, UUID channelId) {
    return gate.readable(userId, channelId).map(access -> queries.channel(userId, channelId));
  }

  @Override
  public Either<MessagingError, List<ChannelMemberView>> members(
      UUID userId, UUID channelId, MemberPosition after, int limit) {
    return gate.readable(userId, channelId).map(access -> queries.members(channelId, after, limit));
  }

  @Override
  public Either<MessagingError, MessagePageView> messages(
      UUID userId, UUID channelId, Around around, UUID messageId, int limit) {
    return gate.readable(userId, channelId)
        .map(access ->
            switch (around) {
              case LATEST -> {
                var items = queries.older(userId, channelId, null, false, limit + 1);
                yield new MessagePageView(first(items, limit), items.size() > limit, false);
              }
              case BEFORE -> {
                var items = queries.older(userId, channelId, messageId, false, limit + 1);
                yield new MessagePageView(
                    first(items, limit),
                    items.size() > limit,
                    items.isEmpty()
                        ? !queries.older(userId, channelId, null, false, 1).isEmpty()
                        : !queries.newer(userId, channelId, items.getFirst().id(), 1).isEmpty());
              }
              case AFTER -> {
                var items = queries.newer(userId, channelId, messageId, limit + 1);
                yield new MessagePageView(
                    first(items, limit).reversed(),
                    !queries.older(userId, channelId, messageId, true, 1).isEmpty(),
                    items.size() > limit);
              }
              case BOTH_SIDES -> {
                var newerLimit = limit / 2;
                var olderLimit = limit - newerLimit;
                var older = queries.older(userId, channelId, messageId, true, olderLimit + 1);
                var newer = queries.newer(userId, channelId, messageId, newerLimit + 1);
                var items = new ArrayList<>(first(newer, newerLimit).reversed());
                items.addAll(first(older, olderLimit));
                yield new MessagePageView(
                    items, older.size() > olderLimit, newer.size() > newerLimit);
              }
            });
  }

  private static <T> List<T> first(List<T> items, int limit) {
    return items.subList(0, Math.min(items.size(), limit));
  }

  @Override
  public Either<MessagingError, MessageView> message(UUID userId, UUID messageId) {
    return gate.readableMessage(userId, messageId).map(it -> queries.message(userId, messageId));
  }

  @Override
  public Either<MessagingError, List<MessageView>> replies(
      UUID userId, UUID rootId, UUID after, int limit) {
    return gate.readableMessage(userId, rootId)
        .map(root -> queries.replies(userId, rootId, after, limit));
  }
}
