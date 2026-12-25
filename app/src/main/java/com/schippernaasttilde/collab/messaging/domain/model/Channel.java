package com.schippernaasttilde.collab.messaging.domain.model;

import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.DmNotEditable;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidRequest;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.jmolecules.ddd.annotation.AggregateRoot;
import org.jmolecules.ddd.annotation.Identity;

/** A channel or a DM. When its last message was sent is only changed in the database. */
@AggregateRoot
public final class Channel {

  /** Plain values, for storing a channel and reading it back. The version is null until then. */
  public record State(
      UUID id,
      UUID workspaceId,
      ChannelKind kind,
      String name,
      String topic,
      Visibility visibility,
      String dmKey,
      UUID createdBy,
      Instant archivedAt,
      Instant createdAt,
      Instant updatedAt,
      Long version) {}

  @Identity private final ChannelId id;
  private final WorkspaceId workspaceId;
  private final ChannelKind kind;
  private ChannelName name;
  private ChannelTopic topic;
  private final Visibility visibility;
  private final DmKey dmKey;
  private final UserId createdBy;
  private Instant archivedAt;
  private final Instant createdAt;
  private Instant updatedAt;
  private final Long version;

  private Channel(State state) {
    id = new ChannelId(state.id());
    workspaceId = new WorkspaceId(state.workspaceId());
    kind = state.kind();
    name = state.name() == null ? null : new ChannelName(state.name());
    topic = state.topic() == null ? ChannelTopic.NONE : new ChannelTopic(state.topic());
    visibility = state.visibility();
    dmKey = state.dmKey() == null ? null : new DmKey(state.dmKey());
    createdBy = new UserId(state.createdBy());
    archivedAt = state.archivedAt();
    createdAt = state.createdAt();
    updatedAt = state.updatedAt();
    version = state.version();
  }

  public static Validation<Seq<InvalidInput>, Channel> validateThenCreate(
      ChannelId id,
      WorkspaceId workspaceId,
      String name,
      String topic,
      Visibility visibility,
      UserId creator,
      Instant now) {
    return Validation.combine(
            ChannelName.validateThenCreate(name), ChannelTopic.validateThenCreate(topic))
        .ap((validName, validTopic) ->
            new Channel(
                new State(
                    id.value(),
                    workspaceId.value(),
                    ChannelKind.CHANNEL,
                    validName.value(),
                    validTopic.orNull(),
                    visibility,
                    null,
                    creator.value(),
                    null,
                    now,
                    now,
                    null)));
  }

  public static Channel dm(
      ChannelId id, WorkspaceId workspaceId, DmKey key, UserId creator, Instant now) {
    return new Channel(
        new State(
            id.value(),
            workspaceId.value(),
            ChannelKind.DM,
            null,
            null,
            Visibility.PRIVATE,
            key.value(),
            creator.value(),
            null,
            now,
            now,
            null));
  }

  /** Reads back what {@link #state()} returned. */
  public static Channel restore(State state) {
    return new Channel(state);
  }

  /** Null leaves a value as it is. */
  public Either<MessagingError, Void> update(
      String newName, String newTopic, Boolean archive, Instant now) {
    if (isDm()) {
      return Either.left(new DmNotEditable(id));
    }
    return Validation.combine(
            newName == null ? Validation.valid(name) : ChannelName.validateThenCreate(newName),
            newTopic == null ? Validation.valid(topic) : ChannelTopic.validateThenCreate(newTopic))
        .ap((validName, validTopic) -> {
          name = validName;
          topic = validTopic;
          if (archive != null && archive != isArchived()) {
            archivedAt = archive ? now : null;
          }
          updatedAt = now;
          return (Void) null;
        })
        .toEither()
        .mapLeft(errors -> new InvalidRequest(errors.toJavaList()));
  }

  public ChannelId id() {
    return id;
  }

  public WorkspaceId workspaceId() {
    return workspaceId;
  }

  public Optional<ChannelName> name() {
    return Optional.ofNullable(name);
  }

  public Visibility visibility() {
    return visibility;
  }

  public boolean isDm() {
    return kind == ChannelKind.DM;
  }

  public boolean isArchived() {
    return archivedAt != null;
  }

  public State state() {
    return new State(
        id.value(),
        workspaceId.value(),
        kind,
        name == null ? null : name.value(),
        topic.orNull(),
        visibility,
        dmKey == null ? null : dmKey.value(),
        createdBy.value(),
        archivedAt,
        createdAt,
        updatedAt,
        version);
  }
}
