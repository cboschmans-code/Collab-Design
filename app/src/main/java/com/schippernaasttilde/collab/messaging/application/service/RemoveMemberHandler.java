package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure;
import com.schippernaasttilde.collab.messaging.application.port.in.RemoveMemberUseCase;
import com.schippernaasttilde.collab.messaging.application.port.out.LiveEventBroadcaster;
import com.schippernaasttilde.collab.messaging.application.port.out.PermissionCache;
import com.schippernaasttilde.collab.messaging.application.view.LiveEvent;
import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelMemberRepository;
import com.schippernaasttilde.collab.messaging.domain.service.ChannelAccessPolicy;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;

public class RemoveMemberHandler implements RemoveMemberUseCase {

  private final ChannelGate gate;
  private final LiveEventBroadcaster live;
  private final ChannelMemberRepository members;
  private final Workspaces workspaces;
  private final PermissionCache cache;
  private final ChannelMemberGate memberGate;

  public RemoveMemberHandler(
      ChannelGate gate,
      LiveEventBroadcaster live,
      ChannelMemberRepository members,
      Workspaces workspaces,
      PermissionCache cache,
      ChannelMemberGate memberGate) {
    this.gate = gate;
    this.live = live;
    this.members = members;
    this.workspaces = workspaces;
    this.cache = cache;
    this.memberGate = memberGate;
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> handle(RemoveMember command) {
    var userId = command.userId();
    var memberId = command.memberId();
    return gate.lockForChange(userId, command.channelId())
        .<Void>flatMap(access ->
            ChannelMemberGate.manageable(access, userId.equals(memberId))
                .flatMap(channel -> memberGate.member(channel, memberId))
                .flatMap(member -> memberGate.keepAnOwner(access, member))
                .map(member -> {
                  members.remove(access.channel().id(), member.userId());
                  tellLeft(access.channel(), member.userId());
                  return null;
                }))
        .mapLeft(MessagingFailures::of);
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
}
