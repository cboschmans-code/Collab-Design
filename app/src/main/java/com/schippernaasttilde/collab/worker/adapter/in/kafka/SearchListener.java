package com.schippernaasttilde.collab.worker.adapter.in.kafka;

import com.schippernaasttilde.collab.worker.application.port.in.search.IndexContent;
import com.schippernaasttilde.collab.worker.application.port.in.search.IndexContent.IndexedDocument;
import com.schippernaasttilde.collab.worker.application.port.in.search.IndexContent.IndexedMessage;
import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Keeps the search index up to date. Files are added by the asset processor. */
@Component
@Profile("worker")
class SearchListener {

  private final IndexContent index;

  SearchListener(IndexContent index) {
    this.index = index;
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
          index.onMessageCreated(
              new IndexedMessage(
                  it.getHeader().getWorkspaceId(),
                  it.getMessageId(),
                  it.getChannelId(),
                  it.getAuthorId(),
                  it.getText().toString(),
                  it.getHeader().getOccurredAt()));
      case com.schippernaasttilde.collab.events.MessageEdited it ->
          index.onMessageEdited(
              it.getMessageId(), it.getText().toString(), it.getHeader().getOccurredAt());
      case com.schippernaasttilde.collab.events.MessageDeleted it ->
          index.onRemoved(it.getMessageId(), it.getHeader().getOccurredAt());
      case com.schippernaasttilde.collab.events.CanvasUpdated it ->
          index.onCanvasUpdated(
              new IndexedDocument(
                  it.getHeader().getWorkspaceId(),
                  it.getDocumentId(),
                  it.getTitle().toString(),
                  it.getPlainText().toString(),
                  it.getSnapshotVersion(),
                  it.getHeader().getOccurredAt()));
      case com.schippernaasttilde.collab.events.DocumentDeleted it ->
          index.onRemoved(it.getDocumentId(), it.getHeader().getOccurredAt());
      case com.schippernaasttilde.collab.events.AssetDeleted it ->
          index.onRemoved(it.getAssetId(), it.getHeader().getOccurredAt());
      case com.schippernaasttilde.collab.events.WorkspaceDeleted it ->
          index.onRemoved(it.getHeader().getWorkspaceId(), it.getHeader().getOccurredAt());
      default -> {
        // Not about something that can be found.
      }
    }
  }
}
