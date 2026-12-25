package com.schippernaasttilde.collab.auth.application.port.in;

import java.time.Duration;

/** The value of the refresh cookie. Never log it. */
public record RefreshToken(String value, Duration timeToLive) {
  @Override
  public String toString() {
    return "RefreshToken[...]";
  }
}
