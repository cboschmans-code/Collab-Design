package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.InvalidField;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.List;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.UUID;

/** Both can be repeated. */
@UseCase
public interface React {

  Either<MessagingFailure, Void> addReaction(AddReaction command);

  Either<MessagingFailure, Void> removeReaction(RemoveReaction command);

  record AddReaction(UUID userId, UUID messageId, String emoji) {

    public AddReaction {
      if (!Input.isText(emoji)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, AddReaction> validateThenCreate(
        UUID userId, UUID messageId, String emoji) {
      return Input.text(emoji, InvalidField.EMOJI)
          .map(it -> new AddReaction(userId, messageId, it))
          .<Seq<InvalidField>>mapError(List::of);
    }
  }

  record RemoveReaction(UUID userId, UUID messageId, String emoji) {

    public RemoveReaction {
      if (!Input.isText(emoji)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, RemoveReaction> validateThenCreate(
        UUID userId, UUID messageId, String emoji) {
      return Input.text(emoji, InvalidField.EMOJI)
          .map(it -> new RemoveReaction(userId, messageId, it))
          .<Seq<InvalidField>>mapError(List::of);
    }
  }
}
