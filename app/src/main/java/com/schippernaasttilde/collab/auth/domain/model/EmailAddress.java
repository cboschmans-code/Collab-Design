package com.schippernaasttilde.collab.auth.domain.model;

import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput.InvalidEmail;
import io.vavr.control.Validation;
import java.util.Locale;
import java.util.regex.Pattern;
import org.jmolecules.ddd.annotation.ValueObject;

/** In lower case, because addresses are compared without looking at case. */
@ValueObject
public record EmailAddress(String value) {

  private static final Pattern FORMAT = Pattern.compile("[^\\s@]{1,64}@[^\\s@]{1,255}");

  public EmailAddress {
    if (!FORMAT.matcher(value).matches()) {
      throw new IllegalArgumentException("Not an email address");
    }
  }

  /** The index tells which address of a request is invalid. */
  public static Validation<InvalidInput, EmailAddress> validateThenCreate(String raw, int index) {
    var value = raw == null ? "" : raw.strip().toLowerCase(Locale.ROOT);
    return FORMAT.matcher(value).matches()
        ? Validation.valid(new EmailAddress(value))
        : Validation.invalid(new InvalidEmail(index));
  }
}
