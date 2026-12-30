package com.schippernaasttilde.collab.worker.application.service.push;

import com.schippernaasttilde.collab.shared.domain.DependencyUnavailable;
import com.schippernaasttilde.collab.worker.application.port.in.push.DeliverPushUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.push.DeliverPushUseCase.DeliverPush;
import com.schippernaasttilde.collab.worker.application.port.out.UserDirectory;
import com.schippernaasttilde.collab.worker.application.port.out.WorkerMetrics;
import com.schippernaasttilde.collab.worker.application.port.out.push.PushGateway;
import com.schippernaasttilde.collab.worker.application.port.out.push.PushMetrics;
import com.schippernaasttilde.collab.worker.application.port.out.push.PushThrottle;
import com.schippernaasttilde.collab.worker.domain.model.notify.NotificationSettings;
import com.schippernaasttilde.collab.worker.domain.model.notify.PushSubscription;
import com.schippernaasttilde.collab.worker.domain.repository.NotificationSettingsRepository;
import com.schippernaasttilde.collab.worker.domain.repository.PushSubscriptionRepository;
import com.schippernaasttilde.collab.worker.domain.service.notify.PushPolicy;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class DeliverPushHandler implements DeliverPushUseCase {

  private static final Logger LOG = LoggerFactory.getLogger(DeliverPushHandler.class);

  private final PushSubscriptionRepository subscriptions;
  private final NotificationSettingsRepository settings;
  private final UserDirectory users;
  private final PushThrottle throttle;
  private final PushGateway gateway;
  private final PushMetrics metrics;
  private final WorkerMetrics jobs;
  private final Clock clock;

  public DeliverPushHandler(
      PushSubscriptionRepository subscriptions,
      NotificationSettingsRepository settings,
      UserDirectory users,
      PushThrottle throttle,
      PushGateway gateway,
      PushMetrics metrics,
      WorkerMetrics jobs,
      Clock clock) {
    this.subscriptions = subscriptions;
    this.settings = settings;
    this.users = users;
    this.throttle = throttle;
    this.gateway = gateway;
    this.metrics = metrics;
    this.jobs = jobs;
    this.clock = clock;
  }

  @Override
  public void handle(DeliverPush push) {
    jobs.run("push", () -> sendAll(push));
  }

  private void sendAll(DeliverPush push) {
    var now = clock.instant();
    if (PushPolicy.isTooLate(push.requestedAt(), now)) {
      metrics.result("expired");
      return;
    }
    var browsers = subscriptions.findAll(push.userId());
    if (browsers.isEmpty() || !wantsPushes(push.userId(), now)) {
      return;
    }
    if (!throttle.claim(push.userId(), push.containerId(), push.notificationId())) {
      metrics.result("throttled");
      return;
    }
    var unavailable = 0;
    for (var it : browsers) {
      if (!throttle.isDelivered(push.notificationId(), it.id()) && !send(push, it)) {
        unavailable++;
      }
    }
    if (unavailable > 0) {
      throw new DependencyUnavailable("Push service", null); // tried again, for these only
    }
  }

  private boolean wantsPushes(UUID userId, Instant now) {
    var person = users.find(Set.of(userId)).get(userId);
    return person != null
        && PushPolicy.mayPush(
            settings.find(userId).orElse(NotificationSettings.DEFAULT), person.timezone(), now);
  }

  /** False when it has to be tried again. */
  private boolean send(DeliverPush push, PushSubscription to) {
    var result =
        gateway.send(
            PushSubscriptionRecordMapper.toRecord(to),
            new PushGateway.Push(
                push.notificationId(), push.title(), push.body(), push.link(), push.urgent()));
    metrics.result(result.name().toLowerCase(Locale.ROOT));
    switch (result) {
      case DELIVERED -> {
        throttle.delivered(push.notificationId(), to.id());
        subscriptions.markSuccess(to.id(), clock.instant());
      }
      case GONE -> subscriptions.delete(to.userId(), to.endpoint());
      case REFUSED -> LOG.warn("The push service refused notification {}", push.notificationId());
      case UNAVAILABLE -> {
        return false;
      }
    }
    return true;
  }
}
