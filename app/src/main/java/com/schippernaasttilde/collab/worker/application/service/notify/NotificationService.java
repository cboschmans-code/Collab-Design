package com.schippernaasttilde.collab.worker.application.service.notify;

import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import com.schippernaasttilde.collab.worker.application.port.in.notify.ManageNotifications;
import com.schippernaasttilde.collab.worker.application.port.out.notify.NotificationQueries;
import com.schippernaasttilde.collab.worker.application.view.NotificationPosition;
import com.schippernaasttilde.collab.worker.domain.error.WorkerError;
import com.schippernaasttilde.collab.worker.domain.error.WorkerError.InvalidRequest;
import com.schippernaasttilde.collab.worker.domain.model.notify.NotificationSettings;
import com.schippernaasttilde.collab.worker.domain.model.notify.PushServices;
import com.schippernaasttilde.collab.worker.domain.model.notify.PushSubscription;
import com.schippernaasttilde.collab.worker.domain.model.notify.QuietHours;
import com.schippernaasttilde.collab.worker.domain.repository.NotificationRepository;
import com.schippernaasttilde.collab.worker.domain.repository.NotificationSettingsRepository;
import com.schippernaasttilde.collab.worker.domain.repository.PushSubscriptionRepository;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

public class NotificationService implements ManageNotifications {

  private final NotificationRepository notifications;
  private final NotificationQueries queries;
  private final NotificationSettingsRepository settings;
  private final PushSubscriptionRepository subscriptions;
  private final PushServices pushServices;
  private final IdGenerator ids;
  private final Clock clock;

  public NotificationService(
      NotificationRepository notifications,
      NotificationQueries queries,
      NotificationSettingsRepository settings,
      PushSubscriptionRepository subscriptions,
      PushServices pushServices,
      IdGenerator ids,
      Clock clock) {
    this.notifications = notifications;
    this.queries = queries;
    this.settings = settings;
    this.subscriptions = subscriptions;
    this.pushServices = pushServices;
    this.ids = ids;
    this.clock = clock;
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
  public void markRead(UUID userId, List<UUID> notificationIds) {
    notifications.markRead(userId, notificationIds, clock.instant());
  }

  @Override
  public void markAllRead(UUID userId) {
    notifications.markAllRead(userId, clock.instant());
  }

  @Override
  public Settings settings(UUID userId) {
    var it = settings.find(userId).orElse(NotificationSettings.DEFAULT);
    return new Settings(
        it.pushEnabled(),
        it.quietHours().map(QuietHours::from).orElse(null),
        it.quietHours().map(QuietHours::to).orElse(null));
  }

  @Override
  @UseCaseTransaction
  public Either<WorkerError, Void> changeSettings(UUID userId, Settings it) {
    return NotificationSettings.validateThenCreate(it.pushEnabled(), it.quietFrom(), it.quietTo())
        .toEither()
        .<WorkerError>mapLeft(error -> new InvalidRequest(List.of(error)))
        .map(valid -> {
          settings.save(userId, valid, clock.instant());
          return null;
        });
  }

  @Override
  @UseCaseTransaction
  public Either<WorkerError, Void> addBrowser(UUID userId, Browser it) {
    return PushSubscription.validateThenCreate(
            ids.next(), userId, it.endpoint(), it.p256dh(), it.auth(), pushServices)
        .toEither()
        .<WorkerError>mapLeft(error -> new InvalidRequest(List.of(error)))
        .map(valid -> {
          subscriptions.save(valid, it.userAgent(), clock.instant());
          return null;
        });
  }

  @Override
  public void removeBrowser(UUID userId, String endpoint) {
    subscriptions.delete(userId, endpoint);
  }
}
