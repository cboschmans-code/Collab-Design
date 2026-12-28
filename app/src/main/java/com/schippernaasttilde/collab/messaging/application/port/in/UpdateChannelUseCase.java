package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.InvalidField;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.List;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.UUID;

/** Renames a channel, changes its topic, or archives it. */
@UseCase
public interface UpdateChannelUseCase {

  Either<MessagingFailure, Void> handle(UpdateChannel command);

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
