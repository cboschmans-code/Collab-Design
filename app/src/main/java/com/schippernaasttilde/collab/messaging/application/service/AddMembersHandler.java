package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.AddMembersUseCase;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure;
import com.schippernaasttilde.collab.messaging.application.port.out.LiveEventBroadcaster;
import com.schippernaasttilde.collab.messaging.application.port.out.PermissionCache;
import com.schippernaasttilde.collab.messaging.application.view.LiveEvent;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.Archived;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.ChannelNotFound;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.DmNotEditable;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.MemberNotFound;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.NotPermitted;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelRole;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelMemberRepository;
import com.schippernaasttilde.collab.messaging.domain.service.ChannelAccessPolicy;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.LinkedHashSet;
import java.util.Set;

public class AddMembersHandler implements AddMembersUseCase {

  private final ChannelGate gate;
  private final LiveEventBroadcaster live;
  private final Clock clock;
  private final ChannelMemberRepository members;
  private final Workspaces workspaces;
  private final PermissionCache cache;

  public AddMembersHandler(
      ChannelGate gate,
      LiveEventBroadcaster live,
      Clock clock,
      ChannelMemberRepository members,
      Workspaces workspaces,
      PermissionCache cache) {
    this.gate = gate;
    this.live = live;
    this.clock = clock;
    this.members = members;
    this.workspaces = workspaces;
    this.cache = cache;
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> handle(AddMembers command) {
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
}
