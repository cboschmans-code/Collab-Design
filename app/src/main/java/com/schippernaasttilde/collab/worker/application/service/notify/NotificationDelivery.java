package com.schippernaasttilde.collab.worker.application.service.notify;

import com.schippernaasttilde.collab.worker.application.port.out.WorkerMetrics;
import com.schippernaasttilde.collab.worker.application.port.out.notify.LiveNotifier;
import com.schippernaasttilde.collab.worker.application.port.out.notify.NotificationRequestPublisher;
import com.schippernaasttilde.collab.worker.application.port.out.notify.PresenceLookup;
import com.schippernaasttilde.collab.worker.application.port.out.notify.ProcessedEvents;
import com.schippernaasttilde.collab.worker.domain.model.notify.Notification;
import com.schippernaasttilde.collab.worker.domain.repository.NotificationRepository;
import com.schippernaasttilde.collab.worker.domain.service.notify.PushPolicy;
import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Saves the notifications, then tells the clients, and only then records the event as done. If we
 * stop halfway, all of it is repeated with the notifications that exist, and their ids tell the
 * push sender what it has sent.
 */
public class NotificationDelivery {

  static final String UNKNOWN = "Someone";
  private static final String GROUP = "collab-worker-notify";

  private final ProcessedEvents processed;
  private final NotificationRepository notifications;
  private final PresenceLookup presence;
  private final LiveNotifier live;
  private final NotificationRequestPublisher pushes;
  private final WorkerMetrics metrics;
  private final Clock clock;

  public NotificationDelivery(
      ProcessedEvents processed,
      NotificationRepository notifications,
      PresenceLookup presence,
      LiveNotifier live,
      NotificationRequestPublisher pushes,
      WorkerMetrics metrics,
      Clock clock) {
    this.processed = processed;
    this.notifications = notifications;
    this.presence = presence;
    this.live = live;
    this.pushes = pushes;
    this.metrics = metrics;
    this.clock = clock;
  }

  void once(UUID eventId, Set<UUID> audience, Runnable work) {
    if (audience.isEmpty() || processed.contains(GROUP, eventId)) {
      return;
    }
    metrics.run("notify", work);
    processed.add(GROUP, eventId, clock.instant());
  }

  /**
   * @param channel null when it is not about one
   */
  void tell(List<Notification> made, String channel) {
    var saved = notifications.saveAll(made);
    live.notified(saved.stream().map(NotificationRecordMapper::toRecord).toList());
    var away = presence.away(saved.stream().map(Notification::userId).collect(Collectors.toSet()));
    pushes.publish(
        saved.stream()
            .filter(it -> away.contains(it.userId()))
            .map(it ->
                new NotificationRequestPublisher.PushRequest(
                    NotificationRecordMapper.toRecord(it), PushPolicy.title(it.kind(), channel)))
            .toList());
  }
}
