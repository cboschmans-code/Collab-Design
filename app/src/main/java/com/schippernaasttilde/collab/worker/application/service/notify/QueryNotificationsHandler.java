package com.schippernaasttilde.collab.worker.application.service.notify;

import com.schippernaasttilde.collab.worker.application.port.in.notify.QueryNotifications;
import com.schippernaasttilde.collab.worker.application.port.out.notify.NotificationQueries;
import com.schippernaasttilde.collab.worker.application.view.NotificationPosition;
import com.schippernaasttilde.collab.worker.domain.model.notify.NotificationSettings;
import com.schippernaasttilde.collab.worker.domain.model.notify.QuietHours;
import com.schippernaasttilde.collab.worker.domain.repository.NotificationSettingsRepository;
import java.util.UUID;

public class QueryNotificationsHandler implements QueryNotifications {

  private final NotificationQueries queries;
  private final NotificationSettingsRepository settings;

  public QueryNotificationsHandler(
      NotificationQueries queries, NotificationSettingsRepository settings) {
    this.queries = queries;
    this.settings = settings;
  }

  @Override
  public Page list(UUID userId, boolean unreadOnly, NotificationPosition after, int limit) {
    var found = queries.page(userId, unreadOnly, after, limit + 1);
    var page = found.subList(0, Math.min(found.size(), limit));
    return new Page(
        page,
        queries.unreadCount(userId),
        found.size() > limit
            ? new NotificationPosition(page.getLast().createdAt(), page.getLast().id())
            : null);
  }

  @Override
  public Settings settings(UUID userId) {
    var it = settings.find(userId).orElse(NotificationSettings.DEFAULT);
    return new Settings(
        it.pushEnabled(),
        it.quietHours().map(QuietHours::from).orElse(null),
        it.quietHours().map(QuietHours::to).orElse(null));
  }
}
