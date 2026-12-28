package com.schippernaasttilde.collab.worker.domain.model.notify;

import com.schippernaasttilde.collab.worker.domain.error.WorkerError.InvalidInput;
import com.schippernaasttilde.collab.worker.domain.error.WorkerError.InvalidInput.InvalidQuietHours;
import io.vavr.control.Validation;
import java.time.LocalTime;
import java.util.Optional;
import org.jmolecules.ddd.annotation.ValueObject;

/** In the user's time zone. May go past midnight. */
@ValueObject
public record QuietHours(LocalTime from, LocalTime to) {

  public QuietHours {
    if (!isValid(from, to)) {
      throw new IllegalArgumentException("Quiet hours need a beginning and another end");
    }
  }

  /** Empty when there are none. */
  public static Validation<InvalidInput, Optional<QuietHours>> validateThenCreate(
      LocalTime from, LocalTime to) {
    if (from == null && to == null) {
      return Validation.valid(Optional.empty());
    }
    return isValid(from, to)
        ? Validation.valid(Optional.of(new QuietHours(from, to)))
        : Validation.invalid(new InvalidQuietHours());
  }

  private static boolean isValid(LocalTime from, LocalTime to) {
    return from != null && to != null && !from.equals(to);
  }

  /** The end is not quiet anymore. */
  public boolean contains(LocalTime time) {
    return from.isBefore(to)
        ? !time.isBefore(from) && time.isBefore(to)
        : !time.isBefore(from) || time.isBefore(to);
  }
}
