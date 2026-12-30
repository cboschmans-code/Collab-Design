package com.schippernaasttilde.collab.worker.application.port.in.notify;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import com.schippernaasttilde.collab.worker.application.view.NotificationPosition;
import com.schippernaasttilde.collab.worker.application.view.NotificationView;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** Everything is about the caller's own notifications. */
@UseCase
public interface QueryNotifications {

  /**
   * @param next null on the last page
   */
  record Page(List<NotificationView> items, int unreadCount, NotificationPosition next) {}

  /**
   * @param quietFrom null, as the other one, when there are no quiet hours
   */
  record Settings(boolean pushEnabled, LocalTime quietFrom, LocalTime quietTo) {}

  Page list(UUID userId, boolean unreadOnly, NotificationPosition after, int limit);

  Settings settings(UUID userId);
}
