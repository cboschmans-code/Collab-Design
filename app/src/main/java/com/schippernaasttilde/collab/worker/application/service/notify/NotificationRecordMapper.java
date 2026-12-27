package com.schippernaasttilde.collab.worker.application.service.notify;

import com.schippernaasttilde.collab.worker.application.port.out.notify.NotificationRecord;
import com.schippernaasttilde.collab.worker.domain.model.notify.Notification;
import com.schippernaasttilde.collab.worker.domain.model.notify.NotificationKind;

/** Between the domain and a stored record. Written by hand: this layer uses no MapStruct. */
final class NotificationRecordMapper {

  private NotificationRecordMapper() {}

  static NotificationRecord toRecord(Notification notification) {
    return new NotificationRecord(
        notification.id(),
        notification.workspaceId(),
        notification.userId(),
        notification.kind().name(),
        notification.containerId(),
        notification.title(),
        notification.body(),
        notification.link(),
        notification.sourceEventId(),
        notification.createdAt());
  }

  static Notification toDomain(NotificationRecord stored) {
    return new Notification(
        stored.id(),
        stored.workspaceId(),
        stored.userId(),
        NotificationKind.valueOf(stored.kind()),
        stored.containerId(),
        stored.title(),
        stored.body(),
        stored.link(),
        stored.sourceEventId(),
        stored.createdAt());
  }
}
