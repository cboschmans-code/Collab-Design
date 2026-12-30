package com.schippernaasttilde.collab.worker.application.service.notify;

import com.schippernaasttilde.collab.worker.application.port.in.notify.MarkNotificationsReadUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.notify.MarkNotificationsReadUseCase.MarkNotificationsRead;
import com.schippernaasttilde.collab.worker.domain.repository.NotificationRepository;
import java.time.Clock;
import java.util.List;

public class MarkNotificationsReadHandler implements MarkNotificationsReadUseCase {

  private final NotificationRepository notifications;
  private final Clock clock;

  public MarkNotificationsReadHandler(NotificationRepository notifications, Clock clock) {
    this.notifications = notifications;
    this.clock = clock;
  }

  @Override
  public void handle(MarkNotificationsRead command) {
    notifications.markRead(command.userId(), List.copyOf(command.ids()), clock.instant());
  }
}
