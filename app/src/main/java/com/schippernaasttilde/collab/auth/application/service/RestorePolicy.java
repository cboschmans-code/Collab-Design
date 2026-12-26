package com.schippernaasttilde.collab.auth.application.service;

import java.time.Duration;
import java.time.Instant;

/**
 * How long a deleted workspace can come back. After that the worker erases it, a part at a time, so
 * then it may not come back even when it is still there.
 */
public record RestorePolicy(Duration window) {

  public RestorePolicy {
    if (!window.isPositive()) {
      throw new IllegalArgumentException("The time to restore a workspace must be positive");
    }
  }

  public boolean mayRestore(Instant deletedAt, Instant now) {
    return deletedAt.isAfter(deletedAfter(now));
  }

  public Instant deletedAfter(Instant now) {
    return now.minus(window);
  }

  public Instant restorableUntil(Instant deletedAt) {
    return deletedAt.plus(window);
  }
}
