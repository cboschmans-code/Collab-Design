package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.out.ChatQueries;
import com.schippernaasttilde.collab.messaging.application.port.out.LiveEventBroadcaster;
import com.schippernaasttilde.collab.messaging.application.view.LiveEvent;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.model.Emoji;
import com.schippernaasttilde.collab.messaging.domain.model.Message;
import io.vavr.control.Either;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

/** Changes a reaction, and tells the clients when that made a difference. */
public class ReactionChanges {

  private final ChatQueries queries;
  private final LiveEventBroadcaster live;

  public ReactionChanges(ChatQueries queries, LiveEventBroadcaster live) {
    this.queries = queries;
    this.live = live;
  }

  Either<MessagingError, Void> apply(
      Message message, UUID userId, String rawEmoji, Predicate<Emoji> change) {
    return Emoji.validateThenCreate(rawEmoji)
        .toEither()
        .<MessagingError>mapLeft(error -> error)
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
