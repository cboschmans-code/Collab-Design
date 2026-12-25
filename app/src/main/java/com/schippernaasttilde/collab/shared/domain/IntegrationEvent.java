package com.schippernaasttilde.collab.shared.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * An event that leaves the module. Its id and time are set once, when it is created: sending can be
 * repeated, and consumers recognise a repeat by the id.
 */
public interface IntegrationEvent {
  UUID eventId();

  Instant occurredAt();
}
