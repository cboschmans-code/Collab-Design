package com.schippernaasttilde.collab.worker.application.service.notify;

import com.schippernaasttilde.collab.worker.application.port.out.notify.NotificationRecords;
import com.schippernaasttilde.collab.worker.domain.model.notify.Notification;
import com.schippernaasttilde.collab.worker.domain.repository.NotificationRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Turns stored records into the domain and back, so that adapters never see it. */
@Service
class StoredNotificationRepository implements NotificationRepository {

  private final NotificationRecords records;

  StoredNotificationRepository(NotificationRecords records) {
    this.records = records;
  }

  @Override
  public List<Notification> saveAll(List<Notification> notifications) {
    var saved =
        records.saveAll(notifications.stream().map(NotificationRecordMapper::toRecord).toList());
    return saved.stream().map(NotificationRecordMapper::toDomain).toList();
  }

  @Override
  public void markRead(UUID userId, List<UUID> ids, Instant at) {
    records.markRead(userId, ids, at);
  }

  @Override
  public void markAllRead(UUID userId, Instant at) {
    records.markAllRead(userId, at);
  }
}
