package com.schippernaasttilde.collab.worker.application.port.out.notify;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The table of notifications. */
public interface NotificationRecords {

  /** Adds those that are new. Returns all of them, with the ids that they have in the database. */
  List<NotificationRecord> saveAll(List<NotificationRecord> notifications);

  void markRead(UUID userId, List<UUID> ids, Instant at);

  void markAllRead(UUID userId, Instant at);
}
