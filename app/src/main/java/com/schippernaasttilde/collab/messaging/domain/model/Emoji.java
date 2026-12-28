package com.schippernaasttilde.collab.messaging.domain.model;

import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput.InvalidEmoji;
import io.vavr.control.Validation;
import java.util.regex.Pattern;
import org.jmolecules.ddd.annotation.ValueObject;

/** One Unicode emoji, or a shortcode such as :tada:. */
@ValueObject
public record Emoji(String value) {

  private static final int MAX_LENGTH = 64;
  private static final Pattern SHORTCODE = Pattern.compile(":[a-z0-9_+-]+:");

  /** One visible character that is made of emoji, joiners and variation selectors only. */
  private static final Pattern UNICODE =
      Pattern.compile("(?=\\X\\z)[\\p{IsEmoji}\\x{200D}\\x{FE0F}\\x{20E3}\\x{E0020}-\\x{E007F}]+");

  public Emoji {
    if (!isEmoji(value)) {
      throw new IllegalArgumentException("Not an emoji");
    }
  }

  public static Validation<InvalidInput, Emoji> validateThenCreate(String raw) {
    return raw != null && isEmoji(raw)
        ? Validation.valid(new Emoji(raw))
        : Validation.invalid(new InvalidEmoji());
  }

  /** The digits, # and * count as emoji for Unicode, because keycaps are made of them. */
  private static boolean isEmoji(String raw) {
    return raw.length() <= MAX_LENGTH
        && (SHORTCODE.matcher(raw).matches()
            || UNICODE.matcher(raw).matches()
                && Character.isEmoji(raw.codePointAt(0))
                && raw.codePoints().anyMatch(it -> it > 0x7F));
  }
}
