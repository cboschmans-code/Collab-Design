package com.schippernaasttilde.collab.worker.application.port.out.notify;

import java.time.Instant;
import java.util.UUID;

public interface ProcessedEvents {

  boolean contains(String consumerGroup, UUID eventId);

  void add(String consumerGroup, UUID eventId, Instant at);
}
