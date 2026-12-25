package com.schippernaasttilde.collab.auth.domain.model;

import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput.InvalidReturnTo;
import io.vavr.control.Validation;
import java.net.URI;
import java.net.URISyntaxException;
import org.jmolecules.ddd.annotation.ValueObject;

/** Where to go after signing in: a path on this site, never another site. */
@ValueObject
public record ReturnToPath(String value) {

  private static final int MAX_LENGTH = 2_000;

  public ReturnToPath {
    if (!isValid(value)) {
      throw new IllegalArgumentException("Not a path on this site");
    }
  }

  /** Nothing given means the home page. */
  public static Validation<InvalidInput, ReturnToPath> validateThenCreate(String raw) {
    var value = raw == null || raw.isEmpty() ? "/" : raw;
    return isValid(value)
        ? Validation.valid(new ReturnToPath(value))
        : Validation.invalid(new InvalidReturnTo());
  }

  private static boolean isValid(String value) {
    // Browsers read "//host" and "/\\host" as another site. URI refuses backslashes and control
    // characters.
    if (value.length() > MAX_LENGTH || !value.startsWith("/") || value.startsWith("//")) {
      return false;
    }
    try {
      var uri = new URI(value);
      return uri.getScheme() == null && uri.getRawAuthority() == null;
    } catch (URISyntaxException e) {
      return false;
    }
  }
}
