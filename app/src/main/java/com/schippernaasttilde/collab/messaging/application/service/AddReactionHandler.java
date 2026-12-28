package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.AddReactionUseCase;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.MessageError.AlreadyDeleted;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.repository.ReactionRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;

public class AddReactionHandler implements AddReactionUseCase {

  private final ReactionRepository reactions;
  private final ChannelGate gate;
  private final Clock clock;
  private final ReactionChanges changes;

  public AddReactionHandler(
      ReactionRepository reactions, ChannelGate gate, Clock clock, ReactionChanges changes) {
    this.reactions = reactions;
    this.gate = gate;
    this.clock = clock;
    this.changes = changes;
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> handle(AddReaction command) {
    var userId = command.userId();
    return gate.readableMessage(userId, command.messageId())
        .map(ChannelGate.MessageAccess::message)
        .<Void>flatMap(message ->
            message.isDeleted()
                ? Either.<MessagingError, Void>left(new AlreadyDeleted(message.id()))
                : changes.apply(
                    message,
                    userId,
                    command.emoji(),
                    emoji ->
                        reactions.add(message.id(), new UserId(userId), emoji, clock.instant())))
        .mapLeft(MessagingFailures::of);
  }
}
