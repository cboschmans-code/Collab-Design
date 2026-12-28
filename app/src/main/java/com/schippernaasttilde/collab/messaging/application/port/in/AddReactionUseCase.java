package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.InvalidField;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.List;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.UUID;

/** Can be repeated. */
@UseCase
public interface AddReactionUseCase {

  Either<MessagingFailure, Void> handle(AddReaction command);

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
}
