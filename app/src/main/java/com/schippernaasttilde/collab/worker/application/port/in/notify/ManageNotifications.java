package com.schippernaasttilde.collab.worker.application.port.in.notify;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure;
import com.schippernaasttilde.collab.worker.application.view.NotificationPosition;
import com.schippernaasttilde.collab.worker.application.view.NotificationView;
import io.vavr.control.Either;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** Everything is about the caller's own notifications and browsers. */
@UseCase
public interface ManageNotifications {

  /**
   * @param next null on the last page
   */
  record Page(List<NotificationView> items, int unreadCount, NotificationPosition next) {}

  /**
   * @param quietFrom null, as the other one, when there are no quiet hours
   */
  record Settings(boolean pushEnabled, LocalTime quietFrom, LocalTime quietTo) {}

  /**
   * @param userAgent null when unknown
   */
  record Browser(String endpoint, String p256dh, String auth, String userAgent) {}

  Page list(UUID userId, boolean unreadOnly, NotificationPosition after, int limit);

  void markRead(UUID userId, List<UUID> ids);

  void markAllRead(UUID userId);

  Settings settings(UUID userId);

  Either<WorkerFailure, Void> changeSettings(UUID userId, Settings settings);

  Either<WorkerFailure, Void> addBrowser(UUID userId, Browser browser);

  void removeBrowser(UUID userId, String endpoint);
}
