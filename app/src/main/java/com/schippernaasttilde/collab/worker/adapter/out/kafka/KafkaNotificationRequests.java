package com.schippernaasttilde.collab.worker.adapter.out.kafka;

import com.schippernaasttilde.collab.shared.domain.DependencyUnavailable;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.worker.application.port.out.notify.NotificationRequestPublisher;
import com.schippernaasttilde.collab.worker.application.port.out.notify.NotificationRequestPublisher.PushRequest;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.avro.specific.SpecificRecord;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
@Profile("worker")
class KafkaNotificationRequests implements NotificationRequestPublisher {

  private static final String TOPIC = "collab.notifications.v1";
  private static final long TIMEOUT_SECONDS = 30;

  private final KafkaTemplate<String, SpecificRecord> kafka;
  private final IdGenerator ids;
  private final Clock clock;

  KafkaNotificationRequests(
      KafkaTemplate<String, SpecificRecord> kafka, IdGenerator ids, Clock clock) {
    this.kafka = kafka;
    this.ids = ids;
    this.clock = clock;
  }

  @Override
  public void publish(List<PushRequest> requests) {
    var sent =
        requests.stream()
            .map(it -> kafka.send(TOPIC, it.notification().userId().toString(), avro(it)))
            .toList();
    try {
      for (var it : sent) {
        it.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new DependencyUnavailable("Kafka", e);
    } catch (ExecutionException | TimeoutException e) {
      throw new DependencyUnavailable("Kafka", e);
    }
  }

  private SpecificRecord avro(PushRequest request) {
    var it = request.notification();
    return new com.schippernaasttilde.collab.events.NotificationRequested(
        new com.schippernaasttilde.collab.events.EventHeader(
            ids.next(), clock.instant(), it.workspaceId(), null),
        it.id(),
        it.userId(),
        com.schippernaasttilde.collab.events.NotificationKind.valueOf(it.kind().name()),
        it.containerId(),
        request.title(),
        "",
        it.link(),
        it.sourceEventId());
  }
}
