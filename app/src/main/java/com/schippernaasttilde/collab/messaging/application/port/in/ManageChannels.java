package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.messaging.ChannelVisibility;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.InvalidField;
import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.List;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

@UseCase
public interface ManageChannels {

  Either<MessagingFailure, ChannelView> create(CreateChannel command);

  /** Finds the DM of exactly these people, and creates it when needed. */
  Either<MessagingFailure, ChannelView> createOrGetDm(OpenDm command);

  Either<MessagingFailure, Void> update(UpdateChannel command);

  /**
   * @param topic null for none
   */
  record CreateChannel(
      UUID userId,
      UUID workspaceId,
      String name,
      String topic,
      ChannelVisibility visibility,
      Set<UUID> memberIds) {

    public CreateChannel {
      if (!Input.isText(name) || !Input.areIds(memberIds)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, CreateChannel> validateThenCreate(
        UUID userId,
        UUID workspaceId,
        String name,
        String topic,
        ChannelVisibility visibility,
        Collection<UUID> memberIds) {
      return Validation.combine(
              Input.text(name, InvalidField.CHANNEL_NAME),
              Input.ids(memberIds, InvalidField.MEMBER_IDS))
          .ap((validName, validIds) ->
              new CreateChannel(userId, workspaceId, validName, topic, visibility, validIds));
    }
  }

  /**
   * @param others at least one, without the caller
   */
  record OpenDm(UUID userId, UUID workspaceId, Set<UUID> others) {

    public OpenDm {
      if (!Input.areIds(others) || others.isEmpty() || others.contains(userId)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    /**
     * @param people may include the caller
     */
    public static Validation<Seq<InvalidField>, OpenDm> validateThenCreate(
        UUID userId, UUID workspaceId, Collection<UUID> people) {
      return Input.ids(people, InvalidField.DM_MEMBERS)
          .flatMap(ids -> {
            var others = new LinkedHashSet<>(ids);
            others.remove(userId);
            return others.isEmpty()
                ? Validation.<InvalidField, OpenDm>invalid(InvalidField.DM_MEMBERS)
                : Validation.<InvalidField, OpenDm>valid(
                    new OpenDm(userId, workspaceId, Collections.unmodifiableSet(others)));
          })
          .<Seq<InvalidField>>mapError(List::of);
    }
  }

  /** Null leaves a value as it is. An empty topic removes it. */
  record UpdateChannel(UUID userId, UUID channelId, String name, String topic, Boolean archived) {

    public UpdateChannel {
      if (name != null && !Input.isText(name)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, UpdateChannel> validateThenCreate(
        UUID userId, UUID channelId, String name, String topic, Boolean archived) {
      return (name == null
              ? Validation.<InvalidField, String>valid(null)
              : Input.text(name, InvalidField.CHANNEL_NAME))
          .map(validName -> new UpdateChannel(userId, channelId, validName, topic, archived))
          .<Seq<InvalidField>>mapError(List::of);
    }
  }
}
