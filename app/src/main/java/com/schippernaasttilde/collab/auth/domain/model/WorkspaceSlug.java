package com.schippernaasttilde.collab.auth.domain.model;

import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput.InvalidSlug;
import io.vavr.control.Validation;
import java.util.regex.Pattern;
import org.jmolecules.ddd.annotation.ValueObject;

/** The workspace's name in URLs. It never changes. */
@ValueObject
public record WorkspaceSlug(String value) {

  private static final Pattern FORMAT = Pattern.compile("[a-z0-9-]{3,40}");

  public WorkspaceSlug {
    if (!isValid(value)) {
      throw new IllegalArgumentException("Not a valid WorkspaceSlug");
    }
  }

  public static Validation<InvalidInput, WorkspaceSlug> validateThenCreate(String raw) {
    var value = raw == null ? "" : raw;
    return isValid(value)
        ? Validation.valid(new WorkspaceSlug(value))
        : Validation.invalid(new InvalidSlug());
  }

  private static boolean isValid(String value) {
    return FORMAT.matcher(value).matches();
  }
}
