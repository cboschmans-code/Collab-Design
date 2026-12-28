package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.MessageCreated;
import com.schippernaasttilde.collab.messaging.MessageDeleted;
import com.schippernaasttilde.collab.messaging.MessageEdited;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure;
import com.schippernaasttilde.collab.messaging.application.port.in.PostMessages;
import com.schippernaasttilde.collab.messaging.application.port.out.AttachmentValidator;
import com.schippernaasttilde.collab.messaging.application.port.out.ChatQueries;
import com.schippernaasttilde.collab.messaging.application.port.out.IntegrationEventPublisher;
import com.schippernaasttilde.collab.messaging.application.port.out.LiveEventBroadcaster;
import com.schippernaasttilde.collab.messaging.application.view.LiveEvent;
import com.schippernaasttilde.collab.messaging.application.view.MessageView;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidRequest;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.MessageError.AttachmentNotAllowed;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.MessageError.MessageNotFound;
import com.schippernaasttilde.collab.messaging.domain.factory.MessageFactory;
import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelMember;
import com.schippernaasttilde.collab.messaging.domain.model.ClientMessageId;
import com.schippernaasttilde.collab.messaging.domain.model.Mentions;
import com.schippernaasttilde.collab.messaging.domain.model.Message;
import com.schippernaasttilde.collab.messaging.domain.model.MessageId;
import com.schippernaasttilde.collab.messaging.domain.model.MessageText;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelMemberRepository;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelRepository;
import com.schippernaasttilde.collab.messaging.domain.repository.MessageRepository;
import com.schippernaasttilde.collab.messaging.domain.service.BroadcastMentionPolicy;
import com.schippernaasttilde.collab.messaging.domain.service.MentionParser;
import com.schippernaasttilde.collab.messaging.domain.service.NotificationAudiencePolicy;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public class PostMessagesHandler implements PostMessages {

  private final MessageRepository messages;
  private final ChannelRepository channels;
  private final ChannelMemberRepository members;
  private final ChannelGate gate;
  private final AttachmentValidator attachments;
  private final ChatQueries queries;
  private final IntegrationEventPublisher publisher;
  private final LiveEventBroadcaster live;
  private final BroadcastMentionPolicy broadcasts;
  private final ChatPolicy policy;
  private final MessageFactory factory;
  private final IdGenerator ids;
  private final Clock clock;

  public PostMessagesHandler(
      MessageRepository messages,
      ChannelRepository channels,
      ChannelMemberRepository members,
      ChannelGate gate,
      AttachmentValidator attachments,
      ChatQueries queries,
      IntegrationEventPublisher publisher,
      LiveEventBroadcaster live,
      BroadcastMentionPolicy broadcasts,
      ChatPolicy policy,
      MessageFactory factory,
      IdGenerator ids,
      Clock clock) {
    this.messages = messages;
    this.channels = channels;
    this.members = members;
    this.gate = gate;
    this.attachments = attachments;
    this.queries = queries;
    this.publisher = publisher;
    this.live = live;
    this.broadcasts = broadcasts;
    this.policy = policy;
    this.factory = factory;
    this.ids = ids;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, MessageView> send(SendMessage command) {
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
    var assets = List.copyOf(new LinkedHashSet<>(command.assetIds()));
    return text(command.text(), !assets.isEmpty())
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
                          mentions(text, access, everyone),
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

  /** Keeps only members of the channel, and @here and @channel only from who may use them. */
  private Mentions mentions(
      MessageText text, ChannelGate.Access access, List<ChannelMember> everyone) {
    var found = MentionParser.parse(text);
    var users = new LinkedHashSet<>(found.users());
    users.retainAll(
        everyone.stream().map(ChannelMember::userId).collect(java.util.stream.Collectors.toSet()));
    var owner = access.member() != null && access.member().isOwner();
    return new Mentions(
        users,
        found.everyone() && broadcasts.mayAddressEveryone(everyone.size(), owner, access.role()));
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

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> edit(UUID userId, UUID messageId, String newText) {
    return gate.readableMessage(userId, messageId)
        .<Void>flatMap(found ->
            text(newText, !found.message().state().assetIds().isEmpty())
                .flatMap(text -> {
                  var message = found.message();
                  var everyone = members.findAll(message.channelId());
                  return message
                      .edit(
                          new UserId(userId),
                          text,
                          mentions(text, found.access(), everyone),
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
                                  messageId, state.channelId(), state.text(), state.editedAt()));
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

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> delete(UUID userId, UUID messageId) {
    return gate.readableMessage(userId, messageId)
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
                      new LiveEvent.MessageDeleted(messageId, state.channelId()));
                  return null;
                }))
        .mapLeft(MessagingFailures::of);
  }

  private Either<MessagingError, MessageText> text(String raw, boolean withFiles) {
    var text =
        withFiles
            ? MessageText.validateThenCreateWithFiles(raw, policy.maxTextLength())
            : MessageText.validateThenCreate(raw, policy.maxTextLength());
    return text.toEither().mapLeft(error -> new InvalidRequest(List.of(error)));
  }
}
