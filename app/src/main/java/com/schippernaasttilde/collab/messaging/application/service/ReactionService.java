package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.React;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidRequest;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.MessageError.AlreadyDeleted;
import com.schippernaasttilde.collab.messaging.domain.model.Emoji;
import com.schippernaasttilde.collab.messaging.domain.model.MessageId;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.repository.ReactionRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

public class ReactionService implements React {

  private final ReactionRepository reactions;
  private final ChannelGate gate;
  private final Clock clock;

  public ReactionService(ReactionRepository reactions, ChannelGate gate, Clock clock) {
    this.reactions = reactions;
    this.gate = gate;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingError, Void> addReaction(UUID userId, UUID messageId, String rawEmoji) {
    return gate.readableMessage(userId, messageId)
        .flatMap(found -> {
          var message = found.message();
          return message.isDeleted()
              ? Either.<MessagingError, Emoji>left(new AlreadyDeleted(message.id()))
              : emoji(rawEmoji);
        })
        .map(emoji -> {
          reactions.add(new MessageId(messageId), new UserId(userId), emoji, clock.instant());
          return null;
        });
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingError, Void> removeReaction(UUID userId, UUID messageId, String rawEmoji) {
    return gate.readableMessage(userId, messageId)
        .flatMap(found -> emoji(rawEmoji))
        .map(emoji -> {
          reactions.remove(new MessageId(messageId), new UserId(userId), emoji);
          return null;
        });
  }

  private static Either<MessagingError, Emoji> emoji(String raw) {
    return Emoji.validateThenCreate(raw)
        .toEither()
        .mapLeft(error -> new InvalidRequest(List.of(error)));
  }
}
