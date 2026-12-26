package com.schippernaasttilde.collab.worker.domain.repository;

import com.schippernaasttilde.collab.worker.domain.model.notify.Notification;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface NotificationRepository {

  /** Adds those that are new. Returns all of them, with the ids that they have in the database. */
  List<Notification> saveAll(List<Notification> notifications);

  void markRead(UUID userId, List<UUID> ids, Instant at);

  void markAllRead(UUID userId, Instant at);
}
