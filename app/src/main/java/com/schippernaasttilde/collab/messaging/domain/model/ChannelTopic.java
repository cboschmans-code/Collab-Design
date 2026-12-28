package com.schippernaasttilde.collab.messaging.domain.model;

import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput.InvalidTopic;
import io.vavr.control.Validation;
import org.jmolecules.ddd.annotation.ValueObject;

/** Empty when there is no topic. */
@ValueObject
public record ChannelTopic(String value) {

  public static final ChannelTopic NONE = new ChannelTopic("");
  private static final int MAX_LENGTH = 250;

  public ChannelTopic {
    if (!isValid(value)) {
      throw new IllegalArgumentException("Not a topic");
    }
  }

  public static Validation<InvalidInput, ChannelTopic> validateThenCreate(String raw) {
    var value = raw == null ? "" : raw.strip();
    return isValid(value)
        ? Validation.valid(new ChannelTopic(value))
        : Validation.invalid(new InvalidTopic());
  }

  private static boolean isValid(String value) {
    return value.length() <= MAX_LENGTH && StorableText.isStorable(value);
  }

  String orNull() {
    return value.isEmpty() ? null : value;
  }
}
