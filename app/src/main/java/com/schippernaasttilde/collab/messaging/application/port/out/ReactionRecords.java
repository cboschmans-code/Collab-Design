package com.schippernaasttilde.collab.messaging.application.port.out;

import java.time.Instant;
import java.util.UUID;

/** The table of reactions. */
public interface ReactionRecords {

  /** Whether it was not there yet. */
  boolean add(UUID messageId, UUID userId, String emoji, Instant now);

  /** Whether it was there. */
  boolean remove(UUID messageId, UUID userId, String emoji);
}
