package com.schippernaasttilde.collab.worker.application.port.out.push;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The table of browsers that want pushes. */
public interface PushSubscriptionRecords {

  List<PushSubscriptionRecord> findAll(UUID userId);

  /**
   * Replaces what is known about the endpoint, also when it was someone else's.
   *
   * @param userAgent null when unknown
   */
  void save(PushSubscriptionRecord subscription, String userAgent, Instant at);

  void delete(UUID userId, String endpoint);

  void markSuccess(UUID id, Instant at);
}
