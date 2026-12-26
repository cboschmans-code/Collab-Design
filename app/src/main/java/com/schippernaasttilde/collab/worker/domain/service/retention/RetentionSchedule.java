package com.schippernaasttilde.collab.worker.domain.service.retention;

import java.time.Duration;
import java.time.Instant;

/** The rules table of the module doc. */
public record RetentionSchedule(Duration softDelete, Duration notifications) {

  private static final Duration UPLOADS = Duration.ofHours(24);
  private static final Duration PROCESSED_EVENTS = Duration.ofDays(14);
  private static final Duration SHORTEST = Duration.ofDays(1);

  public RetentionSchedule {
    if (softDelete.compareTo(SHORTEST) < 0 || notifications.compareTo(SHORTEST) < 0) {
      throw new IllegalArgumentException("Keep everything for at least a day");
    }
  }

  public Instant deletedBefore(Instant now) {
    return now.minus(softDelete);
  }

  public Instant notifiedBefore(Instant now) {
    return now.minus(notifications);
  }

  public Instant uploadedBefore(Instant now) {
    return now.minus(UPLOADS);
  }

  public Instant processedBefore(Instant now) {
    return now.minus(PROCESSED_EVENTS);
  }
}
