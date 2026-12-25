package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.TrackReading;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.MessageError.MessageNotFound;
import com.schippernaasttilde.collab.messaging.domain.model.MessageId;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelMemberRepository;
import com.schippernaasttilde.collab.messaging.domain.repository.MessageRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.util.UUID;

public class ReadStateService implements TrackReading {

  private final ChannelMemberRepository members;
  private final MessageRepository messages;
  private final ChannelGate gate;

  public ReadStateService(
      ChannelMemberRepository members, MessageRepository messages, ChannelGate gate) {
    this.members = members;
    this.messages = messages;
    this.gate = gate;
  }

  /** The message has to exist: a made-up id could mark everything that is still to come as read. */
  @Override
  @UseCaseTransaction
  public Either<MessagingError, Void> markRead(
      UUID userId, UUID channelId, UUID lastReadMessageId) {
    var lastRead = new MessageId(lastReadMessageId);
    return gate.readable(userId, channelId)
        .flatMap(access -> {
          var channel = access.channel().id();
          if (messages.findById(lastRead).filter(it -> it.channelId().equals(channel)).isEmpty()) {
            return Either.left(new MessageNotFound(lastRead));
          }
          members.markRead(channel, new UserId(userId), lastRead);
          return Either.right(null);
        });
  }
}
