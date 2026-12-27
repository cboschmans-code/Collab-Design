package com.schippernaasttilde.collab.worker.application.port.out.notify;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** The table of notification settings. */
public interface NotificationSettingsRecords {

  Optional<NotificationSettingsRecord> find(UUID userId);

  void save(UUID userId, NotificationSettingsRecord settings, Instant at);
}
