package com.schippernaasttilde.collab.worker.application.port.out.notify;

import com.schippernaasttilde.collab.worker.application.view.NotificationPosition;
import com.schippernaasttilde.collab.worker.application.view.NotificationView;
import java.util.List;
import java.util.UUID;

public interface NotificationQueries {

  /** Newest first. */
  List<NotificationView> page(
      UUID userId, boolean unreadOnly, NotificationPosition after, int limit);

  int unreadCount(UUID userId);
}
