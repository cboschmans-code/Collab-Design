package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.messaging.ChannelVisibility;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.InvalidField;
import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

@UseCase
public interface CreateChannelUseCase {

  Either<MessagingFailure, ChannelView> handle(CreateChannel command);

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
}
