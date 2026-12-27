package com.schippernaasttilde.collab.worker.application.service.notify;

import com.schippernaasttilde.collab.worker.application.port.out.notify.NotificationSettingsRecords;
import com.schippernaasttilde.collab.worker.domain.model.notify.NotificationSettings;
import com.schippernaasttilde.collab.worker.domain.repository.NotificationSettingsRepository;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Turns stored records into the domain and back, so that adapters never see it. */
@Service
class StoredNotificationSettingsRepository implements NotificationSettingsRepository {

  private final NotificationSettingsRecords records;

  StoredNotificationSettingsRepository(NotificationSettingsRecords records) {
    this.records = records;
  }

  @Override
  public Optional<NotificationSettings> find(UUID userId) {
    return records.find(userId).map(NotificationSettingsRecordMapper::toDomain);
  }

  @Override
  public void save(UUID userId, NotificationSettings settings, Instant at) {
    records.save(userId, NotificationSettingsRecordMapper.toRecord(settings), at);
  }
}
