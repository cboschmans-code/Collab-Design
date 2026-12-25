package com.schippernaasttilde.collab.auth.domain.model;

import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput.InvalidTimezone;
import io.vavr.control.Validation;
import java.time.ZoneId;
import org.jmolecules.ddd.annotation.ValueObject;

/** An IANA name, such as Europe/Brussels. */
@ValueObject
public record Timezone(String value) {

  public Timezone {
    if (!isValid(value)) {
      throw new IllegalArgumentException("Not a valid Timezone");
    }
  }

  public static Validation<InvalidInput, Timezone> validateThenCreate(String raw) {
    var value = raw == null ? "" : raw.strip();
    return isValid(value)
        ? Validation.valid(new Timezone(value))
        : Validation.invalid(new InvalidTimezone());
  }

  private static boolean isValid(String value) {
    return ZoneId.getAvailableZoneIds().contains(value);
  }
}
