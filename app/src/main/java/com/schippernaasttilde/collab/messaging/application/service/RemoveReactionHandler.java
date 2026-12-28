package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure;
import com.schippernaasttilde.collab.messaging.application.port.in.RemoveReactionUseCase;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.repository.ReactionRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;

public class RemoveReactionHandler implements RemoveReactionUseCase {

  private final ReactionRepository reactions;
  private final ChannelGate gate;
  private final ReactionChanges changes;

  public RemoveReactionHandler(
      ReactionRepository reactions, ChannelGate gate, ReactionChanges changes) {
    this.reactions = reactions;
    this.gate = gate;
    this.changes = changes;
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> handle(RemoveReaction command) {
    var userId = command.userId();
    return gate.readableMessage(userId, command.messageId())
        .map(ChannelGate.MessageAccess::message)
        .<Void>flatMap(message ->
            changes.apply(
                message,
                userId,
                command.emoji(),
                emoji -> reactions.remove(message.id(), new UserId(userId), emoji)))
        .mapLeft(MessagingFailures::of);
  }
}
