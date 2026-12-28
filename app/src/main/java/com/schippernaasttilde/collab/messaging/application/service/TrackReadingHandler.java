package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure;
import com.schippernaasttilde.collab.messaging.application.port.in.TrackReading;
import com.schippernaasttilde.collab.messaging.application.port.out.ChatQueries;
import com.schippernaasttilde.collab.messaging.application.port.out.LiveEventBroadcaster;
import com.schippernaasttilde.collab.messaging.application.view.LiveEvent;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.MessageError.MessageNotFound;
import com.schippernaasttilde.collab.messaging.domain.model.MessageId;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelMemberRepository;
import com.schippernaasttilde.collab.messaging.domain.repository.MessageRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;

public class TrackReadingHandler implements TrackReading {

  private final ChannelMemberRepository members;
  private final MessageRepository messages;
  private final ChannelGate gate;
  private final LiveEventBroadcaster live;
  private final ChatQueries queries;

  public TrackReadingHandler(
      ChannelMemberRepository members,
      MessageRepository messages,
      ChannelGate gate,
      LiveEventBroadcaster live,
      ChatQueries queries) {
    this.members = members;
    this.messages = messages;
    this.gate = gate;
    this.live = live;
    this.queries = queries;
  }

  /** The message has to exist: a made-up id could mark everything that is still to come as read. */
  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> markRead(MarkRead command) {
    var userId = command.userId();
    var channelId = command.channelId();
    var lastRead = new MessageId(command.lastReadMessageId());
    return gate.readable(userId, channelId)
        .<Void>flatMap(access -> {
          var channel = access.channel().id();
          if (messages.findById(lastRead).filter(it -> it.channelId().equals(channel)).isEmpty()) {
            return Either.left(new MessageNotFound(lastRead));
          }
          members.markRead(channel, new UserId(userId), lastRead);
          var membership = queries.channel(userId, channelId).membership();
          if (membership != null) {
            live.toUser(
                userId,
                new LiveEvent.UnreadChanged(
                    channelId, membership.unreadCount(), membership.mentionCount()));
          }
          return Either.right(null);
        })
        .mapLeft(MessagingFailures::of);
  }
}
