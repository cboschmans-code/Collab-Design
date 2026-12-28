package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.MessageEdited;
import com.schippernaasttilde.collab.messaging.application.port.in.EditMessageUseCase;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure;
import com.schippernaasttilde.collab.messaging.application.port.out.IntegrationEventPublisher;
import com.schippernaasttilde.collab.messaging.application.port.out.LiveEventBroadcaster;
import com.schippernaasttilde.collab.messaging.application.view.LiveEvent;
import com.schippernaasttilde.collab.messaging.domain.model.Message;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelMemberRepository;
import com.schippernaasttilde.collab.messaging.domain.repository.MessageRepository;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;

public class EditMessageHandler implements EditMessageUseCase {

  private final ChannelGate gate;
  private final LiveEventBroadcaster live;
  private final Clock clock;
  private final ChannelMemberRepository members;
  private final MessageRepository messages;
  private final IntegrationEventPublisher publisher;
  private final ChatPolicy policy;
  private final IdGenerator ids;
  private final MessageTexts texts;

  public EditMessageHandler(
      ChannelGate gate,
      LiveEventBroadcaster live,
      Clock clock,
      ChannelMemberRepository members,
      MessageRepository messages,
      IntegrationEventPublisher publisher,
      ChatPolicy policy,
      IdGenerator ids,
      MessageTexts texts) {
    this.gate = gate;
    this.live = live;
    this.clock = clock;
    this.members = members;
    this.messages = messages;
    this.publisher = publisher;
    this.policy = policy;
    this.ids = ids;
    this.texts = texts;
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> handle(EditMessage command) {
    return gate.readableMessage(command.userId(), command.messageId())
        .<Void>flatMap(found ->
            texts
                .text(command.text(), !found.message().state().assetIds().isEmpty())
                .flatMap(text -> {
                  var message = found.message();
                  var everyone = members.findAll(message.channelId());
                  return message
                      .edit(
                          new UserId(command.userId()),
                          text,
                          texts.mentions(text, found.access(), everyone),
                          policy.editWindow(),
                          clock.instant())
                      .map(changed -> {
                        if (changed) {
                          messages.save(message);
                          publishEdit(message.state());
                          var state = message.state();
                          live.toChannel(
                              state.channelId(),
                              new LiveEvent.MessageEdited(
                                  command.messageId(),
                                  state.channelId(),
                                  state.text(),
                                  state.editedAt()));
                        }
                        return null;
                      });
                }))
        .mapLeft(MessagingFailures::of);
  }

  private void publishEdit(Message.State state) {
    publisher.publish(
        new MessageEdited(
            ids.next(),
            clock.instant(),
            state.workspaceId(),
            state.id(),
            state.channelId(),
            state.text(),
            state.mentions(),
            state.authorId()));
  }
}
