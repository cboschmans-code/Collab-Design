package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.MessageCreated;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure;
import com.schippernaasttilde.collab.messaging.application.port.in.SendMessageUseCase;
import com.schippernaasttilde.collab.messaging.application.port.out.AttachmentValidator;
import com.schippernaasttilde.collab.messaging.application.port.out.ChatQueries;
import com.schippernaasttilde.collab.messaging.application.port.out.IntegrationEventPublisher;
import com.schippernaasttilde.collab.messaging.application.port.out.LiveEventBroadcaster;
import com.schippernaasttilde.collab.messaging.application.view.LiveEvent;
import com.schippernaasttilde.collab.messaging.application.view.MessageView;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.MessageError.AttachmentNotAllowed;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.MessageError.MessageNotFound;
import com.schippernaasttilde.collab.messaging.domain.factory.MessageFactory;
import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelMember;
import com.schippernaasttilde.collab.messaging.domain.model.ClientMessageId;
import com.schippernaasttilde.collab.messaging.domain.model.Message;
import com.schippernaasttilde.collab.messaging.domain.model.MessageId;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelMemberRepository;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelRepository;
import com.schippernaasttilde.collab.messaging.domain.repository.MessageRepository;
import com.schippernaasttilde.collab.messaging.domain.service.NotificationAudiencePolicy;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public class SendMessageHandler implements SendMessageUseCase {

  private final ChannelGate gate;
  private final ChatQueries queries;
  private final LiveEventBroadcaster live;
  private final Clock clock;
  private final ChannelRepository channels;
  private final ChannelMemberRepository members;
  private final MessageRepository messages;
  private final IntegrationEventPublisher publisher;
  private final IdGenerator ids;
  private final AttachmentValidator attachments;
  private final MessageTexts texts;
  private final MessageFactory factory;

  public SendMessageHandler(
      ChannelGate gate,
      ChatQueries queries,
      LiveEventBroadcaster live,
      Clock clock,
      ChannelRepository channels,
      ChannelMemberRepository members,
      MessageRepository messages,
      IntegrationEventPublisher publisher,
      IdGenerator ids,
      AttachmentValidator attachments,
      MessageTexts texts,
      MessageFactory factory) {
    this.gate = gate;
    this.queries = queries;
    this.live = live;
    this.clock = clock;
    this.channels = channels;
    this.members = members;
    this.messages = messages;
    this.publisher = publisher;
    this.ids = ids;
    this.attachments = attachments;
    this.texts = texts;
    this.factory = factory;
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, MessageView> handle(SendMessage command) {
    var author = new UserId(command.userId());
    var clientId = new ClientMessageId(command.clientId());
    return gate.readable(command.userId(), command.channelId())
        .flatMap(access ->
            messages
                .findSent(author, clientId)
                .<Either<MessagingError, Message>>map(Either::right)
                .orElseGet(() -> post(command, access)))
        .map(it -> queries.message(command.userId(), it.id().value()))
        .mapLeft(MessagingFailures::of);
  }

  private Either<MessagingError, Message> post(SendMessage command, ChannelGate.Access access) {
    var channel = access.channel();
    var author = new UserId(command.userId());
    var assets = List.copyOf(command.assetIds());
    return texts
        .text(command.text(), !assets.isEmpty())
        .flatMap(text ->
            threadRoot(command.threadRootId())
                .flatMap(root -> {
                  var everyone = members.findAll(channel.id());
                  return factory
                      .post(
                          channel,
                          root.orElse(null),
                          author,
                          new ClientMessageId(command.clientId()),
                          text,
                          texts.mentions(text, access, everyone),
                          assets)
                      .flatMap(message -> requireAttachable(message, assets))
                      .map(message -> save(message, root, channel, everyone));
                }));
  }

  private Message save(
      Message message, Optional<Message> root, Channel channel, List<ChannelMember> everyone) {
    messages.save(message);
    channels.recordMessage(channel.id(), message.createdAt());
    root.ifPresent(it -> messages.recordReply(it, message));
    var participants = root.map(it -> messages.threadParticipants(it.id())).orElseGet(Set::of);
    var audience =
        NotificationAudiencePolicy.audience(message, channel.isDm(), everyone, participants);
    var state = message.state();
    publisher.publish(
        new MessageCreated(
            ids.next(),
            clock.instant(),
            state.workspaceId(),
            state.id(),
            state.channelId(),
            state.threadRootId(),
            state.authorId(),
            state.text(),
            state.mentions(),
            audience.stream().map(UserId::value).toList(),
            state.assetIds()));
    tellClients(message, root);
    return message;
  }

  private void tellClients(Message message, Optional<Message> root) {
    var channel = message.channelId().value();
    var author = message.authorId().value();
    live.toChannel(
        channel, new LiveEvent.MessageCreated(queries.message(author, message.id().value())));
    root.map(it -> queries.message(author, it.id().value()))
        .ifPresent(it ->
            live.toChannel(
                channel,
                new LiveEvent.ThreadUpdated(
                    it.id(), it.replyCount(), it.lastReplyAt(), it.participantIds())));
  }

  private Either<MessagingError, Optional<Message>> threadRoot(UUID id) {
    if (id == null) {
      return Either.right(Optional.empty());
    }
    var found = messages.findById(new MessageId(id));
    return found.isPresent()
        ? Either.right(found)
        : Either.left(new MessageNotFound(new MessageId(id)));
  }

  private Either<MessagingError, Message> requireAttachable(Message message, List<UUID> assets) {
    if (assets.isEmpty()) {
      return Either.right(message);
    }
    var state = message.state();
    var refused =
        attachments.refused(state.workspaceId(), state.authorId(), state.channelId(), assets);
    return refused.isEmpty()
        ? Either.right(message)
        : Either.left(new AttachmentNotAllowed(refused));
  }
}
