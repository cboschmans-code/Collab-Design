package com.schippernaasttilde.collab.worker.adapter.in.kafka;

import com.schippernaasttilde.collab.worker.application.port.in.notify.Notify;
import com.schippernaasttilde.collab.worker.application.port.in.notify.Notify.PostedComment;
import com.schippernaasttilde.collab.worker.application.port.in.notify.Notify.PostedMessage;
import com.schippernaasttilde.collab.worker.application.port.in.notify.Notify.SharedDocument;
import java.util.Set;
import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@Profile("worker")
class NotifyListener {

  private final Notify notify;

  NotifyListener(Notify notify) {
    this.notify = notify;
  }

  @KafkaListener(
      topics = {"collab.messages.v1", "collab.canvas.v1"},
      groupId = "collab-worker-notify",
      concurrency = "${collab.worker.concurrency.notify}")
  void tell(ConsumerRecord<String, SpecificRecord> message) {
    switch (message.value()) {
      case com.schippernaasttilde.collab.events.MessageCreated it ->
          notify.onMessageCreated(
              new PostedMessage(
                  it.getHeader().getEventId(),
                  it.getHeader().getOccurredAt(),
                  it.getHeader().getWorkspaceId(),
                  it.getMessageId(),
                  it.getChannelId(),
                  it.getThreadRootId(),
                  it.getAuthorId(),
                  it.getText().toString(),
                  Set.copyOf(it.getMentionedUserIds()),
                  Set.copyOf(it.getNotifyUserIds())));
      case com.schippernaasttilde.collab.events.DocumentShared it ->
          notify.onDocumentShared(
              new SharedDocument(
                  it.getHeader().getEventId(),
                  it.getHeader().getOccurredAt(),
                  it.getHeader().getWorkspaceId(),
                  it.getDocumentId(),
                  it.getTitle().toString(),
                  it.getSharedBy(),
                  Set.copyOf(it.getNewUserIds())));
      case com.schippernaasttilde.collab.events.CommentCreated it ->
          notify.onCommentCreated(
              new PostedComment(
                  it.getHeader().getEventId(),
                  it.getHeader().getOccurredAt(),
                  it.getHeader().getWorkspaceId(),
                  it.getDocumentId(),
                  it.getTitle().toString(),
                  it.getThreadId(),
                  it.getAuthorId(),
                  it.getText().toString(),
                  Set.copyOf(it.getMentionedUserIds()),
                  Set.copyOf(it.getNotifyUserIds())));
      default -> {
        // Nobody hears about it.
      }
    }
  }
}
