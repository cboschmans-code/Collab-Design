package com.schippernaasttilde.collab.messaging.application.view;

import java.util.UUID;

public record PresenceView(UUID userId, Status status) {

  public enum Status {
    ONLINE,
    AWAY,
    OFFLINE
  }
}
