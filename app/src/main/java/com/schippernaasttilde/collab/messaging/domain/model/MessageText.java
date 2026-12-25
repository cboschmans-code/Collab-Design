package com.schippernaasttilde.collab.messaging.domain.model;

import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput.InvalidText;
import io.vavr.control.Validation;
import org.jmolecules.ddd.annotation.ValueObject;

/** Kept exactly as it was sent. Empty only for a message that was purged. */
@ValueObject
public record MessageText(String value) {

  public static Validation<InvalidInput, MessageText> validateThenCreate(
      String raw, int maxLength) {
    var value = raw == null ? "" : raw;
    return !value.isBlank() && value.length() <= maxLength && StorableText.isStorable(value)
        ? Validation.valid(new MessageText(value))
        : Validation.invalid(new InvalidText(value.length(), maxLength));
  }

  @Override
  public String toString() {
    return "MessageText[" + value.length() + " characters]"; // never in a log
  }
}
