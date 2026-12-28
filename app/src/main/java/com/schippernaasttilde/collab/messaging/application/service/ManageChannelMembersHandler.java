package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.ManageChannelMembers;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure;
import com.schippernaasttilde.collab.messaging.application.port.out.LiveEventBroadcaster;
import com.schippernaasttilde.collab.messaging.application.port.out.PermissionCache;
import com.schippernaasttilde.collab.messaging.application.view.LiveEvent;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.Archived;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.ChannelNotFound;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.DmNotEditable;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.LastChannelOwner;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.MemberNotFound;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.NotPermitted;
import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelMember;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelRole;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelMemberRepository;
import com.schippernaasttilde.collab.messaging.domain.service.ChannelAccessPolicy;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/** Every change locks the channel, so two owners cannot both leave because the other one stays. */
public class ManageChannelMembersHandler implements ManageChannelMembers {

  private final ChannelMemberRepository members;
  private final ChannelGate gate;
  private final Workspaces workspaces;
  private final LiveEventBroadcaster live;
  private final PermissionCache cache;
  private final Clock clock;

  public ManageChannelMembersHandler(
      ChannelMemberRepository members,
      ChannelGate gate,
      Workspaces workspaces,
      LiveEventBroadcaster live,
      PermissionCache cache,
      Clock clock) {
    this.members = members;
    this.gate = gate;
    this.workspaces = workspaces;
    this.live = live;
    this.cache = cache;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> add(AddMembers command) {
    var userId = command.userId();
    var channelId = command.channelId();
    var users = new LinkedHashSet<UserId>();
    command.newMembers().forEach(it -> users.add(new UserId(it)));
    return gate.lockForChange(userId, channelId)
        .<Void>flatMap(access -> {
          var channel = access.channel();
          var joining = users.equals(Set.of(new UserId(userId)));
          var allowed =
              joining && ChannelAccessPolicy.canJoin(channel, access.role())
                  || ChannelAccessPolicy.canAddOthers(
                      channel, access.role(), access.member(), members.hasOwner(channel.id()));
          if (!allowed && !access.canRead()) {
            return Either.left(new ChannelNotFound(channel.id()));
          }
          if (channel.isDm()) {
            return Either.left(new DmNotEditable(channel.id()));
          }
          if (joining && access.member() != null) {
            return Either.right(null);
          }
          if (!allowed) {
            return Either.left(new NotPermitted());
          }
          if (channel.isArchived()) {
            return Either.left(new Archived(channel.id()));
          }
          if (!workspaces.areMembers(users, channel.workspaceId())) {
            return Either.left(new MemberNotFound());
          }
          for (var joined : members.add(channel, users, ChannelRole.MEMBER, clock.instant())) {
            var event = new LiveEvent.MemberJoined(channelId, joined.value());
            live.toChannel(channelId, event);
            live.toUser(joined.value(), event);
            cache.evict(joined.value(), channel.workspaceId().value());
          }
          return Either.right(null);
        })
        .mapLeft(MessagingFailures::of);
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> changeRole(ChangeRole command) {
    var newRole = ChannelMemberRecordMapper.toDomain(command.role());
    return gate.lockForChange(command.userId(), command.channelId())
        .<Void>flatMap(access ->
            manageable(access, false)
                .flatMap(channel -> member(channel, command.memberId()))
                .flatMap(member ->
                    newRole == ChannelRole.OWNER
                        ? Either.<MessagingError, ChannelMember>right(member)
                        : keepAnOwner(access, member))
                .map(member -> {
                  members.changeRole(access.channel().id(), member.userId(), newRole);
                  return null;
                }))
        .mapLeft(MessagingFailures::of);
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> mute(MuteChannel command) {
    var userId = command.userId();
    var channelId = command.channelId();
    var muted = command.muted();
    return gate.readable(userId, channelId)
        .<Void>flatMap(access -> {
          var channel = access.channel().id();
          var member = access.member();
          if (member == null) {
            return Either.left(new ChannelNotFound(channel));
          }
          if (member.muted() != muted) {
            members.mute(channel, member.userId(), muted);
            live.toUser(userId, new LiveEvent.MuteChanged(channelId, muted));
          }
          return Either.right(null);
        })
        .mapLeft(MessagingFailures::of);
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> remove(RemoveMember command) {
    var userId = command.userId();
    var memberId = command.memberId();
    return gate.lockForChange(userId, command.channelId())
        .<Void>flatMap(access ->
            manageable(access, userId.equals(memberId))
                .flatMap(channel -> member(channel, memberId))
                .flatMap(member -> keepAnOwner(access, member))
                .map(member -> {
                  members.remove(access.channel().id(), member.userId());
                  tellLeft(access.channel(), member.userId());
                  return null;
                }))
        .mapLeft(MessagingFailures::of);
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> removeFromWorkspace(RemoveFromWorkspace command) {
    var userId = command.userId();
    var workspaceId = command.workspaceId();
    members
        .removeFromWorkspace(new UserId(userId), new WorkspaceId(workspaceId), command.leftAt())
        .forEach(it -> live.toChannel(it.value(), new LiveEvent.MemberLeft(it.value(), userId)));
    live.toUser(userId, new LiveEvent.AccessRevoked(null, workspaceId));
    cache.evict(userId, workspaceId);
    return Either.right(null);
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> tellWorkspaceChanged(TellWorkspaceChanged command) {
    var workspaceId = command.workspaceId();
    var event =
        workspaces.exists(workspaceId)
            ? new LiveEvent.WorkspaceRestored(workspaceId)
            : new LiveEvent.WorkspaceDeleted(workspaceId);
    for (var it : workspaces.everyoneIn(workspaceId)) {
      cache.evict(it, workspaceId);
      live.toUser(it, event);
    }
    return Either.right(null);
  }

  private void tellLeft(Channel channel, UserId user) {
    var id = channel.id().value();
    var event = new LiveEvent.MemberLeft(id, user.value());
    live.toChannel(id, event);
    live.toUser(user.value(), event);
    cache.evict(user.value(), channel.workspaceId().value());
    var canStillRead =
        workspaces
            .roleOf(user, channel.workspaceId())
            .filter(role -> ChannelAccessPolicy.canRead(channel, role, null))
            .isPresent();
    if (!canStillRead) {
      live.toUser(user.value(), new LiveEvent.AccessRevoked(id, null));
    }
  }

  private static Either<MessagingError, Channel> manageable(
      ChannelGate.Access access, boolean self) {
    var channel = access.channel();
    if (!access.canManage() && !access.canRead()) {
      return Either.left(new ChannelNotFound(channel.id()));
    }
    if (channel.isDm()) {
      return Either.left(new DmNotEditable(channel.id()));
    }
    return self || access.canManage() ? Either.right(channel) : Either.left(new NotPermitted());
  }

  private Either<MessagingError, ChannelMember> member(Channel channel, UUID memberId) {
    return members
        .find(channel.id(), new UserId(memberId))
        .<Either<MessagingError, ChannelMember>>map(Either::right)
        .orElseGet(() -> Either.left(new MemberNotFound()));
  }

  /** Workspace admins may leave a channel without an owner: they can appoint another. */
  private Either<MessagingError, ChannelMember> keepAnOwner(
      ChannelGate.Access access, ChannelMember member) {
    var id = access.channel().id();
    return member.isOwner() && !access.role().isAdmin() && members.isOnlyOwner(id, member.userId())
        ? Either.left(new LastChannelOwner(id))
        : Either.right(member);
  }
}
