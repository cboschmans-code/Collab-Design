package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.ChannelNotFound;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.DmNotEditable;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.LastChannelOwner;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.MemberNotFound;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.NotPermitted;
import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelMember;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelMemberRepository;
import io.vavr.control.Either;
import java.util.UUID;

/**
 * What changing the role of a member and taking them out share. Callers have locked the channel, so
 * two owners cannot both leave because the other one stays.
 */
public class ChannelMemberGate {

  private final ChannelMemberRepository members;

  public ChannelMemberGate(ChannelMemberRepository members) {
    this.members = members;
  }

  static Either<MessagingError, Channel> manageable(ChannelGate.Access access, boolean self) {
    var channel = access.channel();
    if (!access.canManage() && !access.canRead()) {
      return Either.left(new ChannelNotFound(channel.id()));
    }
    if (channel.isDm()) {
      return Either.left(new DmNotEditable(channel.id()));
    }
    return self || access.canManage() ? Either.right(channel) : Either.left(new NotPermitted());
  }

  Either<MessagingError, ChannelMember> member(Channel channel, UUID memberId) {
    return members
        .find(channel.id(), new UserId(memberId))
        .<Either<MessagingError, ChannelMember>>map(Either::right)
        .orElseGet(() -> Either.left(new MemberNotFound()));
  }

  /** Workspace admins may leave a channel without an owner: they can appoint another. */
  Either<MessagingError, ChannelMember> keepAnOwner(
      ChannelGate.Access access, ChannelMember member) {
    var id = access.channel().id();
    return member.isOwner() && !access.role().isAdmin() && members.isOnlyOwner(id, member.userId())
        ? Either.left(new LastChannelOwner(id))
        : Either.right(member);
  }
}
