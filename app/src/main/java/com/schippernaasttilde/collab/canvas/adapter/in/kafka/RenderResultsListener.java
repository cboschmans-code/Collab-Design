package com.schippernaasttilde.collab.canvas.adapter.in.kafka;

import com.schippernaasttilde.collab.canvas.application.port.in.ManageExports;
import com.schippernaasttilde.collab.canvas.application.port.in.ManageThumbnails;
import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** What the worker made. Its own group: Assets reads other records from the same topic. */
@Component
@Profile("app")
class RenderResultsListener {

  private final ManageThumbnails thumbnails;
  private final ManageExports exports;

  RenderResultsListener(ManageThumbnails thumbnails, ManageExports exports) {
    this.thumbnails = thumbnails;
    this.exports = exports;
  }

  @KafkaListener(topics = "collab.jobs-results.v1", groupId = "collab-app-jobs-results-canvas")
  void on(ConsumerRecord<String, SpecificRecord> message) {
    switch (message.value()) {
      case com.schippernaasttilde.collab.events.ThumbnailCreated it ->
          thumbnails.created(
              it.getDocumentId(), it.getSnapshotVersion(), it.getObjectKey().toString());
      case com.schippernaasttilde.collab.events.ExportCompleted it -> completed(it);
      case null, default -> {}
    }
  }

  private void completed(com.schippernaasttilde.collab.events.ExportCompleted it) {
    if (it.getStatus() == com.schippernaasttilde.collab.events.ExportStatus.COMPLETED
        && it.getObjectKey() != null) {
      exports.complete(it.getExportId(), it.getObjectKey().toString());
    } else {
      exports.fail(it.getExportId(), String.valueOf(it.getError()));
    }
  }
}
