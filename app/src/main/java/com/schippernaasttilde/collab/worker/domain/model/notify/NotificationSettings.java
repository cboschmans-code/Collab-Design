package com.schippernaasttilde.collab.worker.domain.model.notify;

import com.schippernaasttilde.collab.worker.domain.error.WorkerError.InvalidInput;
import io.vavr.control.Validation;
import java.time.LocalTime;
import java.util.Optional;
import org.jmolecules.ddd.annotation.ValueObject;

@ValueObject
public record NotificationSettings(boolean pushEnabled, Optional<QuietHours> quietHours) {

  public static final NotificationSettings DEFAULT =
      new NotificationSettings(true, Optional.empty());

  public static Validation<InvalidInput, NotificationSettings> validateThenCreate(
      boolean pushEnabled, LocalTime quietFrom, LocalTime quietTo) {
    return QuietHours.validateThenCreate(quietFrom, quietTo)
        .map(it -> new NotificationSettings(pushEnabled, it));
  }
}
