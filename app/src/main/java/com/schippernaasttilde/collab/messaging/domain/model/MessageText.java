package com.schippernaasttilde.collab.messaging.domain.model;

import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput.InvalidText;
import io.vavr.control.Validation;
import org.jmolecules.ddd.annotation.ValueObject;

/** Kept exactly as it was sent. Empty only for a message of just files, or one that was purged. */
@ValueObject
public record MessageText(String value) {

  /** Not its length: the limit is configuration, and may have been higher once. */
  public MessageText {
    if (!StorableText.isStorable(value)) {
      throw new IllegalArgumentException("Not a text that can be stored");
    }
  }

  public static Validation<InvalidInput, MessageText> validateThenCreate(
      String raw, int maxLength) {
    var value = raw == null ? "" : raw;
    return !value.isBlank() && value.length() <= maxLength && StorableText.isStorable(value)
        ? Validation.valid(new MessageText(value))
        : Validation.invalid(new InvalidText(value.length(), maxLength));
  }

  /** Whoever sends a file does not have to add text. */
  public static Validation<InvalidInput, MessageText> validateThenCreateWithFiles(
      String raw, int maxLength) {
    return raw == null || raw.isBlank()
        ? Validation.valid(new MessageText(""))
        : validateThenCreate(raw, maxLength);
  }

  @Override
  public String toString() {
    return "MessageText[" + value.length() + " characters]"; // never in a log
  }
}
