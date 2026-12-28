package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.InvalidField;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.List;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.UUID;

@UseCase
public interface EditMessageUseCase {

  Either<MessagingFailure, Void> handle(EditMessage command);

  /**
   * @param text may be blank: whether the message has files is not known here
   */
  record EditMessage(UUID userId, UUID messageId, String text) {

    public EditMessage {
      if (text == null) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, EditMessage> validateThenCreate(
        UUID userId, UUID messageId, String text) {
      return text == null
          ? Validation.invalid(List.of(InvalidField.TEXT))
          : Validation.valid(new EditMessage(userId, messageId, text));
    }
  }
}
