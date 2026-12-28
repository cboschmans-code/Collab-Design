package com.schippernaasttilde.collab.messaging.adapter.in.web;

import static com.schippernaasttilde.collab.messaging.adapter.in.web.MessagingProblems.valid;

import com.schippernaasttilde.collab.messaging.application.port.in.AddReactionUseCase;
import com.schippernaasttilde.collab.messaging.application.port.in.AddReactionUseCase.AddReaction;
import com.schippernaasttilde.collab.messaging.application.port.in.DeleteMessageUseCase;
import com.schippernaasttilde.collab.messaging.application.port.in.DeleteMessageUseCase.DeleteMessage;
import com.schippernaasttilde.collab.messaging.application.port.in.EditMessageUseCase;
import com.schippernaasttilde.collab.messaging.application.port.in.EditMessageUseCase.EditMessage;
import com.schippernaasttilde.collab.messaging.application.port.in.QueryChat;
import com.schippernaasttilde.collab.messaging.application.port.in.QueryChat.Around;
import com.schippernaasttilde.collab.messaging.application.port.in.RemoveReactionUseCase;
import com.schippernaasttilde.collab.messaging.application.port.in.RemoveReactionUseCase.RemoveReaction;
import com.schippernaasttilde.collab.messaging.application.port.in.SendMessageUseCase;
import com.schippernaasttilde.collab.messaging.application.port.in.SendMessageUseCase.SendMessage;
import com.schippernaasttilde.collab.shared.ratelimit.RateLimits;
import com.schippernaasttilde.collab.shared.security.CurrentUser;
import com.schippernaasttilde.collab.shared.web.Cursors;
import com.schippernaasttilde.collab.shared.web.Problems;
import java.time.Duration;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("app")
class MessagesController implements com.schippernaasttilde.contracts.messaging.api.MessagesApi {

  private final SendMessageUseCase sendMessage;
  private final EditMessageUseCase editMessage;
  private final DeleteMessageUseCase deleteMessage;
  private final AddReactionUseCase addReaction;
  private final RemoveReactionUseCase removeReaction;
  private final QueryChat chat;
  private final RateLimits rateLimits;
  private final SendMetrics metrics;
  private final int sendsPerSecond;
  private final int reactionsPerMinute;

  MessagesController(
      SendMessageUseCase sendMessage,
      EditMessageUseCase editMessage,
      DeleteMessageUseCase deleteMessage,
      AddReactionUseCase addReaction,
      RemoveReactionUseCase removeReaction,
      QueryChat chat,
      RateLimits rateLimits,
      SendMetrics metrics,
      @Value("${collab.messaging.sends-per-second}") int sendsPerSecond,
      @Value("${collab.messaging.reactions-per-minute}") int reactionsPerMinute) {
    this.sendMessage = sendMessage;
    this.editMessage = editMessage;
    this.deleteMessage = deleteMessage;
    this.addReaction = addReaction;
    this.removeReaction = removeReaction;
    this.chat = chat;
    this.rateLimits = rateLimits;
    this.metrics = metrics;
    this.sendsPerSecond = sendsPerSecond;
    this.reactionsPerMinute = reactionsPerMinute;
  }

  @Override
  public ResponseEntity<com.schippernaasttilde.contracts.messaging.model.MessagePage> listMessages(
      UUID id, UUID before, UUID after, UUID around, Integer limit) {
    if (Stream.of(before, after, around).filter(Objects::nonNull).count() > 1) {
      throw new ErrorResponseException(
          HttpStatus.BAD_REQUEST, Problems.of(HttpStatus.BAD_REQUEST, "INVALID_REQUEST"), null);
    }
    var userId = CurrentUser.get().id();
    var page =
        (before != null
                ? chat.messages(userId, id, Around.BEFORE, before, limit)
                : after != null
                    ? chat.messages(userId, id, Around.AFTER, after, limit)
                    : around != null
                        ? chat.messages(userId, id, Around.BOTH_SIDES, around, limit)
                        : chat.messages(userId, id, Around.LATEST, null, limit))
            .getOrElseThrow(MessagingProblems::exception);
    return ResponseEntity.ok(
        new com.schippernaasttilde.contracts.messaging.model.MessagePage(
            page.items().stream().map(ApiModels::message).toList(),
            page.hasOlder(),
            page.hasNewer()));
  }

  @Override
  public ResponseEntity<com.schippernaasttilde.contracts.messaging.model.ReplyList> listReplies(
      UUID id, String cursor, Integer limit) {
    var after =
        cursor == null ? null : Cursors.decode(cursor, 1, it -> UUID.fromString(it.getFirst()));
    var found =
        chat.replies(CurrentUser.get().id(), id, after, limit + 1)
            .getOrElseThrow(MessagingProblems::exception);
    var page = found.subList(0, Math.min(found.size(), limit));
    return ResponseEntity.ok(
        new com.schippernaasttilde.contracts.messaging.model.ReplyList(
                page.stream().map(ApiModels::message).toList())
            .nextCursor(
                found.size() > limit ? Cursors.encode(page.getLast().id().toString()) : null));
  }

  @Override
  public ResponseEntity<com.schippernaasttilde.contracts.messaging.model.Message> sendMessage(
      UUID id, com.schippernaasttilde.contracts.messaging.model.NewMessage request) {
    var userId = CurrentUser.get().id();
    rateLimits.check("message-sends", userId, sendsPerSecond, Duration.ofSeconds(1));
    var command =
        SendMessage.validateThenCreate(
            userId,
            id,
            request.getClientId(),
            request.getText(),
            request.getThreadRootId(),
            ApiModels.orEmpty(request.getAssetIds()));
    var sent =
        metrics
            .measure(
                () -> valid(command).flatMap(sendMessage::handle),
                it -> it.isRight() ? null : MessagingProblems.code(it.getLeft()))
            .getOrElseThrow(MessagingProblems::exception);
    return ResponseEntity.status(HttpStatus.CREATED).body(ApiModels.message(sent));
  }

  @Override
  public ResponseEntity<com.schippernaasttilde.contracts.messaging.model.Message> getMessage(
      UUID id) {
    return ResponseEntity.ok(
        ApiModels.message(
            chat.message(CurrentUser.get().id(), id).getOrElseThrow(MessagingProblems::exception)));
  }

  @Override
  public ResponseEntity<Void> editMessage(
      UUID id, com.schippernaasttilde.contracts.messaging.model.MessageEdit request) {
    valid(EditMessage.validateThenCreate(CurrentUser.get().id(), id, request.getText()))
        .flatMap(editMessage::handle)
        .getOrElseThrow(MessagingProblems::exception);
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<Void> deleteMessage(UUID id) {
    deleteMessage
        .handle(new DeleteMessage(CurrentUser.get().id(), id))
        .getOrElseThrow(MessagingProblems::exception);
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<Void> addReaction(UUID id, String emoji) {
    var userId = CurrentUser.get().id();
    rateLimits.check("reactions", userId, reactionsPerMinute, Duration.ofMinutes(1));
    valid(AddReaction.validateThenCreate(userId, id, emoji))
        .flatMap(addReaction::handle)
        .getOrElseThrow(MessagingProblems::exception);
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<Void> removeReaction(UUID id, String emoji) {
    valid(RemoveReaction.validateThenCreate(CurrentUser.get().id(), id, emoji))
        .flatMap(removeReaction::handle)
        .getOrElseThrow(MessagingProblems::exception);
    return ResponseEntity.noContent().build();
  }
}
