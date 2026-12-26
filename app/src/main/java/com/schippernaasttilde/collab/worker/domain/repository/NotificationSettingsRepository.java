package com.schippernaasttilde.collab.worker.domain.repository;

import com.schippernaasttilde.collab.worker.domain.model.notify.NotificationSettings;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface NotificationSettingsRepository {

  Optional<NotificationSettings> find(UUID userId);

  void save(UUID userId, NotificationSettings settings, Instant at);
}
