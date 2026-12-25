package com.schippernaasttilde.collab.messaging.domain.model;

import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.Archived;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.MessageError.AlreadyDeleted;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.MessageError.EditWindowClosed;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.MessageError.MessageNotFound;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.MessageError.ReplyToReply;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.NotPermitted;
import io.vavr.control.Either;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jmolecules.ddd.annotation.AggregateRoot;
import org.jmolecules.ddd.annotation.Identity;

/** A message or a reply. The thread's counts are only changed in the database. */
@AggregateRoot
public final class Message {

  /** Plain values, for storing a message and reading it back. The version is null until then. */
  public record State(
      UUID id,
      UUID workspaceId,
      UUID channelId,
      UUID threadRootId,
      UUID authorId,
      UUID clientId,
      String text,
      List<UUID> mentions,
      boolean mentionsEveryone,
      List<UUID> assetIds,
      Instant editedAt,
      Instant deletedAt,
      Instant createdAt,
      Instant updatedAt,
      Long version) {}

  @Identity private final MessageId id;
  private final WorkspaceId workspaceId;
  private final ChannelId channelId;
  private final MessageId threadRootId;
  private final UserId authorId;
  private final ClientMessageId clientId;
  private MessageText text;
  private Mentions mentions;
  private final List<UUID> assetIds;
  private Instant editedAt;
  private Instant deletedAt;
  private final Instant createdAt;
  private Instant updatedAt;
  private final Long version;

  private Message(State state) {
    id = new MessageId(state.id());
    workspaceId = new WorkspaceId(state.workspaceId());
    channelId = new ChannelId(state.channelId());
    threadRootId = state.threadRootId() == null ? null : new MessageId(state.threadRootId());
    authorId = new UserId(state.authorId());
    clientId = new ClientMessageId(state.clientId());
    text = new MessageText(state.text());
    var users = new LinkedHashSet<UserId>();
    state.mentions().forEach(it -> users.add(new UserId(it)));
    mentions = new Mentions(users, state.mentionsEveryone());
    assetIds = List.copyOf(state.assetIds());
    editedAt = state.editedAt();
    deletedAt = state.deletedAt();
    createdAt = state.createdAt();
    updatedAt = state.updatedAt();
    version = state.version();
  }

  /**
   * @param threadRoot null when this is not a reply
   */
  public static Either<MessagingError, Message> post(
      MessageId id,
      Channel channel,
      Message threadRoot,
      UserId author,
      ClientMessageId clientId,
      MessageText text,
      Mentions mentions,
      List<UUID> assetIds,
      Instant now) {
    if (channel.isArchived()) {
      return Either.left(new Archived(channel.id()));
    }
    if (threadRoot != null && !threadRoot.channelId.equals(channel.id())) {
      return Either.left(new MessageNotFound(threadRoot.id));
    }
    if (threadRoot != null && threadRoot.threadRootId != null) {
      return Either.left(new ReplyToReply(threadRoot.id));
    }
    return Either.right(
        new Message(
            new State(
                id.value(),
                channel.workspaceId().value(),
                channel.id().value(),
                threadRoot == null ? null : threadRoot.id.value(),
                author.value(),
                clientId.value(),
                text.value(),
                ids(mentions),
                mentions.everyone(),
                assetIds,
                null,
                null,
                now,
                now,
                null)));
  }

  /** Reads back what {@link #state()} returned. */
  public static Message restore(State state) {
    return new Message(state);
  }

  /** Right of whether anything changed. */
  public Either<MessagingError, Boolean> edit(
      UserId editor, MessageText newText, Mentions newMentions, Duration window, Instant now) {
    if (!editor.equals(authorId)) {
      return Either.left(new NotPermitted());
    }
    if (isDeleted()) {
      return Either.left(new AlreadyDeleted(id));
    }
    if (now.isAfter(createdAt.plus(window))) {
      return Either.left(new EditWindowClosed(id));
    }
    if (newText.equals(text)) {
      return Either.right(false);
    }
    text = newText;
    mentions = newMentions;
    editedAt = now;
    updatedAt = now;
    return Either.right(true);
  }

  public Either<MessagingError, Void> delete(UserId actor, boolean actorIsAdmin, Instant now) {
    if (!actor.equals(authorId) && !actorIsAdmin) {
      return Either.left(new NotPermitted());
    }
    if (isDeleted()) {
      return Either.left(new AlreadyDeleted(id));
    }
    deletedAt = now;
    updatedAt = now;
    return Either.right(null);
  }

  public MessageId id() {
    return id;
  }

  public ChannelId channelId() {
    return channelId;
  }

  public Optional<MessageId> threadRootId() {
    return Optional.ofNullable(threadRootId);
  }

  public UserId authorId() {
    return authorId;
  }

  public Mentions mentions() {
    return mentions;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public boolean isDeleted() {
    return deletedAt != null;
  }

  private static List<UUID> ids(Mentions mentions) {
    return mentions.users().stream().map(UserId::value).toList();
  }

  public State state() {
    return new State(
        id.value(),
        workspaceId.value(),
        channelId.value(),
        threadRootId == null ? null : threadRootId.value(),
        authorId.value(),
        clientId.value(),
        text.value(),
        ids(mentions),
        mentions.everyone(),
        assetIds,
        editedAt,
        deletedAt,
        createdAt,
        updatedAt,
        version);
  }
}
