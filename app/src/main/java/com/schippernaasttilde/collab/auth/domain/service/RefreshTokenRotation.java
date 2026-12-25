package com.schippernaasttilde.collab.auth.domain.service;

import com.schippernaasttilde.collab.auth.domain.model.RefreshTokenHash;
import com.schippernaasttilde.collab.auth.domain.model.Session;
import com.schippernaasttilde.collab.auth.domain.model.SessionPolicy;
import java.time.Instant;

/** Decides what to do with a refresh token that led to this session. */
public final class RefreshTokenRotation {

  public enum Outcome {
    /** The current token: replace it. */
    ROTATE,
    /** Replaced moments ago, by another tab: hand out the current token once more. */
    REPEAT,
    /** Replaced longer ago. Someone may have stolen it, so the session has to end. */
    REUSED
  }

  private RefreshTokenRotation() {}

  public static Outcome decide(Session session, RefreshTokenHash presented, Instant now) {
    if (session.isCurrent(presented)) {
      return Outcome.ROTATE;
    }
    return session.wasRetiredWithin(presented, SessionPolicy.GRACE_WINDOW, now)
        ? Outcome.REPEAT
        : Outcome.REUSED;
  }
}
