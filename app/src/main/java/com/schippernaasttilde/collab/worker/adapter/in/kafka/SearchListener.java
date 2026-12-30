package com.schippernaasttilde.collab.worker.adapter.in.kafka;

import static com.schippernaasttilde.collab.worker.adapter.in.kafka.Commands.complete;

import com.schippernaasttilde.collab.worker.application.port.in.search.IndexDocumentUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.search.IndexDocumentUseCase.IndexDocument;
import com.schippernaasttilde.collab.worker.application.port.in.search.IndexEditedMessageUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.search.IndexEditedMessageUseCase.IndexEditedMessage;
import com.schippernaasttilde.collab.worker.application.port.in.search.IndexMessageUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.search.IndexMessageUseCase.IndexMessage;
import com.schippernaasttilde.collab.worker.application.port.in.search.RemoveFromIndexUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.search.RemoveFromIndexUseCase.RemoveFromIndex;
import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Keeps the search index up to date. Files are added by the asset processor. */
@Component
@Profile("worker")
class SearchListener {

  private final IndexMessageUseCase indexMessage;
  private final IndexEditedMessageUseCase indexEditedMessage;
  private final IndexDocumentUseCase indexDocument;
  private final RemoveFromIndexUseCase removeFromIndex;

  SearchListener(
      IndexMessageUseCase indexMessage,
      IndexEditedMessageUseCase indexEditedMessage,
      IndexDocumentUseCase indexDocument,
      RemoveFromIndexUseCase removeFromIndex) {
    this.indexMessage = indexMessage;
    this.indexEditedMessage = indexEditedMessage;
    this.indexDocument = indexDocument;
    this.removeFromIndex = removeFromIndex;
  }

  @KafkaListener(
      topics = {
        "collab.messages.v1",
        "collab.canvas.v1",
        "collab.assets.v1",
        "collab.workspaces.v1"
      },
      groupId = "collab-worker-search",
      concurrency = "${collab.worker.concurrency.search}")
  void index(ConsumerRecord<String, SpecificRecord> message) {
    switch (message.value()) {
      case com.schippernaasttilde.collab.events.MessageCreated it ->
          indexMessage.handle(
              new IndexMessage(
                  it.getHeader().getWorkspaceId(),
                  it.getMessageId(),
                  it.getChannelId(),
                  it.getAuthorId(),
                  it.getText().toString(),
                  it.getHeader().getOccurredAt()));
      case com.schippernaasttilde.collab.events.MessageEdited it ->
          indexEditedMessage.handle(
              new IndexEditedMessage(
                  it.getMessageId(), it.getText().toString(), it.getHeader().getOccurredAt()));
      case com.schippernaasttilde.collab.events.MessageDeleted it ->
          removeFromIndex.handle(
              new RemoveFromIndex(it.getMessageId(), it.getHeader().getOccurredAt()));
      case com.schippernaasttilde.collab.events.CanvasUpdated it ->
          indexDocument.handle(
              complete(
                  IndexDocument.validateThenCreate(
                      it.getHeader().getWorkspaceId(),
                      it.getDocumentId(),
                      it.getTitle().toString(),
                      it.getPlainText().toString(),
                      it.getHeader().getOccurredAt())));
      case com.schippernaasttilde.collab.events.DocumentDeleted it ->
          removeFromIndex.handle(
              new RemoveFromIndex(it.getDocumentId(), it.getHeader().getOccurredAt()));
      case com.schippernaasttilde.collab.events.AssetDeleted it ->
          removeFromIndex.handle(
              new RemoveFromIndex(it.getAssetId(), it.getHeader().getOccurredAt()));
      default -> {
        // Not about something that can be found. A deleted workspace can come back, so its entries
        // stay until it is erased. Until then, only members may search, and it has none.
      }
    }
  }
}
