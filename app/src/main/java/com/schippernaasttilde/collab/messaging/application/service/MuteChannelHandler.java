package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure;
import com.schippernaasttilde.collab.messaging.application.port.in.MuteChannelUseCase;
import com.schippernaasttilde.collab.messaging.application.port.out.LiveEventBroadcaster;
import com.schippernaasttilde.collab.messaging.application.view.LiveEvent;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.ChannelNotFound;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelMemberRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;

public class MuteChannelHandler implements MuteChannelUseCase {

  private final ChannelGate gate;
  private final LiveEventBroadcaster live;
  private final ChannelMemberRepository members;

  public MuteChannelHandler(
      ChannelGate gate, LiveEventBroadcaster live, ChannelMemberRepository members) {
    this.gate = gate;
    this.live = live;
    this.members = members;
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> handle(MuteChannel command) {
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
}
