package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.ChannelChanged;
import com.schippernaasttilde.collab.messaging.ChannelVisibility;
import com.schippernaasttilde.collab.messaging.application.port.in.ManageChannels;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure;
import com.schippernaasttilde.collab.messaging.application.port.out.ChatQueries;
import com.schippernaasttilde.collab.messaging.application.port.out.IntegrationEventPublisher;
import com.schippernaasttilde.collab.messaging.application.port.out.LiveEventBroadcaster;
import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import com.schippernaasttilde.collab.messaging.application.view.LiveEvent;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.ChannelNotFound;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.MemberNotFound;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.NameTaken;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput.InvalidDmMembers;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidRequest;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.NotPermitted;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.WorkspaceNotFound;
import com.schippernaasttilde.collab.messaging.domain.factory.ChannelFactory;
import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelRole;
import com.schippernaasttilde.collab.messaging.domain.model.DmKey;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.model.Visibility;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceRole;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelMemberRepository;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelRepository;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public class ManageChannelsHandler implements ManageChannels {

  private final ChannelRepository channels;
  private final ChannelMemberRepository members;
  private final ChannelGate gate;
  private final Workspaces workspaces;
  private final ChatQueries queries;
  private final IntegrationEventPublisher publisher;
  private final LiveEventBroadcaster live;
  private final ChatPolicy policy;
  private final ChannelFactory factory;
  private final IdGenerator ids;
  private final Clock clock;

  public ManageChannelsHandler(
      ChannelRepository channels,
      ChannelMemberRepository members,
      ChannelGate gate,
      Workspaces workspaces,
      ChatQueries queries,
      IntegrationEventPublisher publisher,
      LiveEventBroadcaster live,
      ChatPolicy policy,
      ChannelFactory factory,
      IdGenerator ids,
      Clock clock) {
    this.channels = channels;
    this.members = members;
    this.gate = gate;
    this.workspaces = workspaces;
    this.queries = queries;
    this.publisher = publisher;
    this.live = live;
    this.policy = policy;
    this.factory = factory;
    this.ids = ids;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, ChannelView> create(CreateChannel command) {
    var workspaceId = new WorkspaceId(command.workspaceId());
    var creator = new UserId(command.userId());
    return role(creator, workspaceId)
        .flatMap(role ->
            role == WorkspaceRole.GUEST
                ? Either.<MessagingError, Channel>left(new NotPermitted())
                : factory
                    .create(
                        workspaceId,
                        command.name(),
                        command.topic(),
                        Visibility.valueOf(command.visibility().name()),
                        creator)
                    .toEither()
                    .mapLeft(errors -> new InvalidRequest(errors.toJavaList())))
        .flatMap(this::requireFreeName)
        .flatMap(channel -> {
          var others = users(command.memberIds());
          others.remove(creator);
          if (!workspaces.areMembers(others, workspaceId)) {
            return Either.left(new MemberNotFound());
          }
          channels.save(channel);
          var now = channel.state().createdAt();
          members.add(channel, List.of(creator), ChannelRole.OWNER, now);
          tellJoined(channel, members.add(channel, others, ChannelRole.MEMBER, now));
          tellJoined(channel, List.of(creator));
          publishChange(channel, creator);
          return Either.right(queries.channel(command.userId(), channel.id().value()));
        })
        .mapLeft(MessagingFailures::of);
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, ChannelView> createOrGetDm(
      UUID userId, UUID workspaceId, Collection<UUID> otherIds) {
    var workspace = new WorkspaceId(workspaceId);
    var caller = new UserId(userId);
    var others = users(otherIds);
    others.remove(caller);
    return role(caller, workspace)
        .flatMap(role -> {
          if (others.isEmpty() || others.size() >= policy.maxDmMembers()) {
            var error = new InvalidDmMembers(others.size() + 1, policy.maxDmMembers());
            return Either.left(new InvalidRequest(List.of(error)));
          }
          if (!workspaces.areMembers(others, workspace)) {
            return Either.left(new MemberNotFound());
          }
          var everyone = new LinkedHashSet<>(others);
          everyone.add(caller);
          var key = DmKey.of(everyone);
          var existing = channels.findDm(workspace, key);
          if (existing.isEmpty()
              && role == WorkspaceRole.GUEST
              && !knows(caller, workspace, others)) {
            return Either.left(new NotPermitted());
          }
          var dm = existing.orElseGet(() -> startDm(workspace, key, caller));
          // Also for an existing one: someone may have left the workspace and come back.
          tellJoined(dm, members.add(dm, everyone, ChannelRole.MEMBER, clock.instant()));
          return Either.right(queries.channel(userId, dm.id().value()));
        })
        .mapLeft(MessagingFailures::of);
  }

  private Channel startDm(WorkspaceId workspace, DmKey key, UserId caller) {
    var dm = factory.dm(workspace, key, caller);
    channels.save(dm);
    publishChange(dm, caller);
    return dm;
  }

  private boolean knows(UserId caller, WorkspaceId workspace, Set<UserId> others) {
    var ids = others.stream().map(UserId::value).collect(java.util.stream.Collectors.toSet());
    return queries.shareChannels(caller.value(), workspace.value(), ids);
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> update(UpdateChannel command) {
    return gate.lockForChange(command.userId(), command.channelId())
        .<Void>flatMap(access -> {
          var channel = access.channel();
          if (!access.canManage()) {
            return Either.left(
                access.canRead() ? new NotPermitted() : new ChannelNotFound(channel.id()));
          }
          var before = channel.state();
          return channel
              .update(command.name(), command.topic(), command.archived(), clock.instant())
              .flatMap(ok -> {
                var after = channel.state();
                var renamed = !Objects.equals(before.name(), after.name());
                return renamed
                    ? requireFreeName(channel)
                    : Either.<MessagingError, Channel>right(channel);
              })
              .map(ok -> {
                channels.save(channel);
                var after = channel.state();
                if (!Objects.equals(before.name(), after.name())
                    || !Objects.equals(before.archivedAt(), after.archivedAt())) {
                  publishChange(channel, new UserId(command.userId()));
                }
                if (!sameToReaders(before, after)) {
                  live.toChannel(
                      command.channelId(),
                      new LiveEvent.ChannelUpdated(
                          queries.channel(command.userId(), command.channelId())));
                }
                return null;
              });
        })
        .mapLeft(MessagingFailures::of);
  }

  private static boolean sameToReaders(Channel.State before, Channel.State after) {
    return Objects.equals(before.name(), after.name())
        && Objects.equals(before.topic(), after.topic())
        && Objects.equals(before.archivedAt(), after.archivedAt());
  }

  private void tellJoined(Channel channel, List<UserId> joined) {
    var id = channel.id().value();
    joined.forEach(it -> live.toUser(it.value(), new LiveEvent.MemberJoined(id, it.value())));
  }

  private Either<MessagingError, Channel> requireFreeName(Channel channel) {
    var name = channel.name().orElseThrow();
    return channels.isNameTaken(channel.workspaceId(), name)
        ? Either.left(new NameTaken(name))
        : Either.right(channel);
  }

  private Either<MessagingError, WorkspaceRole> role(UserId user, WorkspaceId workspace) {
    return workspaces
        .roleOf(user, workspace)
        .<Either<MessagingError, WorkspaceRole>>map(Either::right)
        .orElseGet(() -> Either.left(new WorkspaceNotFound()));
  }

  private void publishChange(Channel channel, UserId actor) {
    var state = channel.state();
    publisher.publish(
        new ChannelChanged(
            ids.next(),
            clock.instant(),
            state.workspaceId(),
            state.id(),
            state.name(),
            ChannelVisibility.valueOf(state.visibility().name()),
            channel.isArchived(),
            actor.value()));
  }

  private static Set<UserId> users(Collection<UUID> ids) {
    var users = new LinkedHashSet<UserId>();
    ids.forEach(it -> users.add(new UserId(it)));
    return users;
  }
}
