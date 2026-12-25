package com.schippernaasttilde.collab.messaging.domain.model;

import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput.InvalidChannelName;
import io.vavr.control.Validation;
import java.util.regex.Pattern;
import org.jmolecules.ddd.annotation.ValueObject;

@ValueObject
public record ChannelName(String value) {

  private static final Pattern FORMAT = Pattern.compile("[a-z0-9_-]{1,80}");

  public ChannelName {
    if (!FORMAT.matcher(value).matches()) {
      throw new IllegalArgumentException("Not a channel name");
    }
  }

  public static Validation<InvalidInput, ChannelName> validateThenCreate(String raw) {
    return raw != null && FORMAT.matcher(raw).matches()
        ? Validation.valid(new ChannelName(raw))
        : Validation.invalid(new InvalidChannelName());
  }
}
