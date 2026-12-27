package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure;
import com.schippernaasttilde.collab.messaging.application.port.in.React;
import com.schippernaasttilde.collab.messaging.application.port.out.ChatQueries;
import com.schippernaasttilde.collab.messaging.application.port.out.LiveEventBroadcaster;
import com.schippernaasttilde.collab.messaging.application.view.LiveEvent;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidRequest;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.MessageError.AlreadyDeleted;
import com.schippernaasttilde.collab.messaging.domain.model.Emoji;
import com.schippernaasttilde.collab.messaging.domain.model.Message;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.repository.ReactionRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

public class ReactionService implements React {

  private final ReactionRepository reactions;
  private final ChannelGate gate;
  private final ChatQueries queries;
  private final LiveEventBroadcaster live;
  private final Clock clock;

  public ReactionService(
      ReactionRepository reactions,
      ChannelGate gate,
      ChatQueries queries,
      LiveEventBroadcaster live,
      Clock clock) {
    this.reactions = reactions;
    this.gate = gate;
    this.queries = queries;
    this.live = live;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> addReaction(UUID userId, UUID messageId, String rawEmoji) {
    return gate.readableMessage(userId, messageId)
        .map(ChannelGate.MessageAccess::message)
        .<Void>flatMap(message ->
            message.isDeleted()
                ? Either.<MessagingError, Void>left(new AlreadyDeleted(message.id()))
                : change(
                    message,
                    userId,
                    rawEmoji,
                    emoji ->
                        reactions.add(message.id(), new UserId(userId), emoji, clock.instant())))
        .mapLeft(MessagingFailures::of);
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> removeReaction(
      UUID userId, UUID messageId, String rawEmoji) {
    return gate.readableMessage(userId, messageId)
        .map(ChannelGate.MessageAccess::message)
        .<Void>flatMap(message ->
            change(
                message,
                userId,
                rawEmoji,
                emoji -> reactions.remove(message.id(), new UserId(userId), emoji)))
        .mapLeft(MessagingFailures::of);
  }

  private Either<MessagingError, Void> change(
      Message message, UUID userId, String rawEmoji, Predicate<Emoji> change) {
    return Emoji.validateThenCreate(rawEmoji)
        .toEither()
        .<MessagingError>mapLeft(error -> new InvalidRequest(List.of(error)))
        .map(emoji -> {
          if (change.test(emoji) && !message.isDeleted()) {
            tellClients(message, userId, emoji.value());
          }
          return null;
        });
  }

  private void tellClients(Message message, UUID userId, String emoji) {
    var id = message.id().value();
    var left =
        queries.message(userId, id).reactions().stream()
            .filter(it -> it.emoji().equals(emoji))
            .findFirst()
            .map(it -> new LiveEvent.ReactionChanged(id, emoji, it.count(), it.userIds()))
            .orElseGet(() -> new LiveEvent.ReactionChanged(id, emoji, 0, List.of()));
    live.toChannel(message.channelId().value(), left);
  }
}
