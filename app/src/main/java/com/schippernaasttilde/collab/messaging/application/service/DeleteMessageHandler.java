package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.MessageDeleted;
import com.schippernaasttilde.collab.messaging.application.port.in.DeleteMessageUseCase;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure;
import com.schippernaasttilde.collab.messaging.application.port.out.IntegrationEventPublisher;
import com.schippernaasttilde.collab.messaging.application.port.out.LiveEventBroadcaster;
import com.schippernaasttilde.collab.messaging.application.view.LiveEvent;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.repository.MessageRepository;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;

public class DeleteMessageHandler implements DeleteMessageUseCase {

  private final ChannelGate gate;
  private final LiveEventBroadcaster live;
  private final Clock clock;
  private final MessageRepository messages;
  private final IntegrationEventPublisher publisher;
  private final IdGenerator ids;

  public DeleteMessageHandler(
      ChannelGate gate,
      LiveEventBroadcaster live,
      Clock clock,
      MessageRepository messages,
      IntegrationEventPublisher publisher,
      IdGenerator ids) {
    this.gate = gate;
    this.live = live;
    this.clock = clock;
    this.messages = messages;
    this.publisher = publisher;
    this.ids = ids;
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> handle(DeleteMessage command) {
    var userId = command.userId();
    return gate.readableMessage(userId, command.messageId())
        .<Void>flatMap(found ->
            found
                .message()
                .delete(new UserId(userId), found.access().role().isAdmin(), clock.instant())
                .map(ok -> {
                  messages.save(found.message());
                  var state = found.message().state();
                  publisher.publish(
                      new MessageDeleted(
                          ids.next(),
                          clock.instant(),
                          state.workspaceId(),
                          state.id(),
                          state.channelId(),
                          userId));
                  live.toChannel(
                      state.channelId(),
                      new LiveEvent.MessageDeleted(command.messageId(), state.channelId()));
                  return null;
                }))
        .mapLeft(MessagingFailures::of);
  }
}
