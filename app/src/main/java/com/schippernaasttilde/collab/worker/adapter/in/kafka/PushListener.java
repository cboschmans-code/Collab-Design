package com.schippernaasttilde.collab.worker.adapter.in.kafka;

import com.schippernaasttilde.collab.worker.application.port.in.push.DeliverPush;
import com.schippernaasttilde.collab.worker.application.port.in.push.DeliverPush.RequestedPush;
import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@Profile("worker")
class PushListener {

  private final DeliverPush pushes;

  PushListener(DeliverPush pushes) {
    this.pushes = pushes;
  }

  /** A few at a time: each can wait for several push services. */
  @KafkaListener(
      topics = "collab.notifications.v1",
      groupId = "collab-worker-push",
      concurrency = "${collab.worker.concurrency.push}",
      properties = {
        "max.poll.interval.ms=600000",
        "connections.max.idle.ms=660000",
        "max.poll.records=10"
      })
  void push(ConsumerRecord<String, SpecificRecord> message) {
    if (message.value() instanceof com.schippernaasttilde.collab.events.NotificationRequested it) {
      pushes.deliver(
          new RequestedPush(
              it.getNotificationId(),
              it.getUserId(),
              it.getContainerId(),
              it.getKind() == com.schippernaasttilde.collab.events.NotificationKind.DM,
              it.getTitle().toString(),
              it.getBody().toString(),
              it.getLink().toString(),
              it.getHeader().getOccurredAt()));
    }
  }
}
