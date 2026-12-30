package com.schippernaasttilde.collab.worker.adapter.in.kafka;

import static com.schippernaasttilde.collab.worker.adapter.in.kafka.Commands.complete;

import com.schippernaasttilde.collab.worker.application.port.in.notify.NotifyAboutCommentUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.notify.NotifyAboutCommentUseCase.NotifyAboutComment;
import com.schippernaasttilde.collab.worker.application.port.in.notify.NotifyAboutMessageUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.notify.NotifyAboutMessageUseCase.NotifyAboutMessage;
import com.schippernaasttilde.collab.worker.application.port.in.notify.NotifyAboutSharedDocumentUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.notify.NotifyAboutSharedDocumentUseCase.NotifyAboutSharedDocument;
import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
@Profile("worker")
class NotifyListener {

  private final NotifyAboutMessageUseCase aboutMessage;
  private final NotifyAboutSharedDocumentUseCase aboutSharedDocument;
  private final NotifyAboutCommentUseCase aboutComment;

  NotifyListener(
      NotifyAboutMessageUseCase aboutMessage,
      NotifyAboutSharedDocumentUseCase aboutSharedDocument,
      NotifyAboutCommentUseCase aboutComment) {
    this.aboutMessage = aboutMessage;
    this.aboutSharedDocument = aboutSharedDocument;
    this.aboutComment = aboutComment;
  }

  @KafkaListener(
      topics = {"collab.messages.v1", "collab.canvas.v1"},
      groupId = "collab-worker-notify",
      concurrency = "${collab.worker.concurrency.notify}")
  void tell(ConsumerRecord<String, SpecificRecord> message) {
    switch (message.value()) {
      case com.schippernaasttilde.collab.events.MessageCreated it ->
          aboutMessage.handle(
              complete(
                  NotifyAboutMessage.validateThenCreate(
                      it.getHeader().getEventId(),
                      it.getHeader().getOccurredAt(),
                      it.getHeader().getWorkspaceId(),
                      it.getMessageId(),
                      it.getChannelId(),
                      it.getThreadRootId(),
                      it.getAuthorId(),
                      it.getText().toString(),
                      it.getMentionedUserIds(),
                      it.getNotifyUserIds())));
      case com.schippernaasttilde.collab.events.DocumentShared it ->
          aboutSharedDocument.handle(
              complete(
                  NotifyAboutSharedDocument.validateThenCreate(
                      it.getHeader().getEventId(),
                      it.getHeader().getOccurredAt(),
                      it.getHeader().getWorkspaceId(),
                      it.getDocumentId(),
                      it.getTitle().toString(),
                      it.getSharedBy(),
                      it.getNewUserIds())));
      case com.schippernaasttilde.collab.events.CommentCreated it ->
          aboutComment.handle(
              complete(
                  NotifyAboutComment.validateThenCreate(
                      it.getHeader().getEventId(),
                      it.getHeader().getOccurredAt(),
                      it.getHeader().getWorkspaceId(),
                      it.getDocumentId(),
                      it.getTitle().toString(),
                      it.getThreadId(),
                      it.getAuthorId(),
                      it.getText().toString(),
                      it.getMentionedUserIds(),
                      it.getNotifyUserIds())));
      default -> {
        // Nobody hears about it.
      }
    }
  }
}
