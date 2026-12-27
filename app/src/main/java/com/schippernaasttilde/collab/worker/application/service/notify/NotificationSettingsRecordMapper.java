package com.schippernaasttilde.collab.worker.application.service.notify;

import com.schippernaasttilde.collab.worker.application.port.out.notify.NotificationSettingsRecord;
import com.schippernaasttilde.collab.worker.domain.model.notify.NotificationSettings;
import com.schippernaasttilde.collab.worker.domain.model.notify.QuietHours;
import java.util.Optional;

/** Between the domain and a stored record. Written by hand: this layer uses no MapStruct. */
final class NotificationSettingsRecordMapper {

  private NotificationSettingsRecordMapper() {}

  static NotificationSettingsRecord toRecord(NotificationSettings settings) {
    return new NotificationSettingsRecord(
        settings.pushEnabled(),
        settings.quietHours().map(QuietHours::from).orElse(null),
        settings.quietHours().map(QuietHours::to).orElse(null));
  }

  static NotificationSettings toDomain(NotificationSettingsRecord stored) {
    return new NotificationSettings(
        stored.pushEnabled(),
        stored.quietFrom() == null || stored.quietTo() == null
            ? Optional.empty()
            : Optional.of(new QuietHours(stored.quietFrom(), stored.quietTo())));
  }
}
