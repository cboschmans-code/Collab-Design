package com.schippernaasttilde.collab.worker.domain.repository;

import com.schippernaasttilde.collab.worker.domain.model.notify.PushSubscription;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface PushSubscriptionRepository {

  List<PushSubscription> findAll(UUID userId);

  /**
   * Replaces what is known about the endpoint, also when it was someone else's.
   *
   * @param userAgent null when unknown
   */
  void save(PushSubscription subscription, String userAgent, Instant at);

  void delete(UUID userId, String endpoint);

  void markSuccess(UUID id, Instant at);
}
