package com.schippernaasttilde.collab.worker.application.service.notify;

import com.schippernaasttilde.collab.worker.application.port.in.notify.MarkAllNotificationsReadUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.notify.MarkAllNotificationsReadUseCase.MarkAllNotificationsRead;
import com.schippernaasttilde.collab.worker.domain.repository.NotificationRepository;
import java.time.Clock;

public class MarkAllNotificationsReadHandler implements MarkAllNotificationsReadUseCase {

  private final NotificationRepository notifications;
  private final Clock clock;

  public MarkAllNotificationsReadHandler(NotificationRepository notifications, Clock clock) {
    this.notifications = notifications;
    this.clock = clock;
  }

  @Override
  public void handle(MarkAllNotificationsRead command) {
    notifications.markAllRead(command.userId(), clock.instant());
  }
}
