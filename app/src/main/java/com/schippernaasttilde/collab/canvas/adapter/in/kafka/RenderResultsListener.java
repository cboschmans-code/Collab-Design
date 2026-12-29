package com.schippernaasttilde.collab.canvas.adapter.in.kafka;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.InvalidField;
import com.schippernaasttilde.collab.canvas.application.port.in.CompleteExportUseCase;
import com.schippernaasttilde.collab.canvas.application.port.in.CompleteExportUseCase.CompleteExport;
import com.schippernaasttilde.collab.canvas.application.port.in.FailExportUseCase;
import com.schippernaasttilde.collab.canvas.application.port.in.FailExportUseCase.FailExport;
import com.schippernaasttilde.collab.canvas.application.port.in.RecordThumbnailUseCase;
import com.schippernaasttilde.collab.canvas.application.port.in.RecordThumbnailUseCase.RecordThumbnail;
import com.schippernaasttilde.collab.shared.kafka.PoisonRecordException;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** What the worker made. Its own group: Assets reads other records from the same topic. */
@Component
@Profile("app")
class RenderResultsListener {

  private final RecordThumbnailUseCase recordThumbnail;
  private final CompleteExportUseCase completeExport;
  private final FailExportUseCase failExport;

  RenderResultsListener(
      RecordThumbnailUseCase recordThumbnail,
      CompleteExportUseCase completeExport,
      FailExportUseCase failExport) {
    this.recordThumbnail = recordThumbnail;
    this.completeExport = completeExport;
    this.failExport = failExport;
  }

  @KafkaListener(topics = "collab.jobs-results.v1", groupId = "collab-app-jobs-results-canvas")
  void on(ConsumerRecord<String, SpecificRecord> message) {
    switch (message.value()) {
      case com.schippernaasttilde.collab.events.ThumbnailCreated it ->
          recordThumbnail.handle(
              complete(
                  RecordThumbnail.validateThenCreate(
                      it.getDocumentId(), it.getSnapshotVersion(), it.getObjectKey().toString())));
      case com.schippernaasttilde.collab.events.ExportCompleted it -> completed(it);
      case null, default -> {}
    }
  }

  private void completed(com.schippernaasttilde.collab.events.ExportCompleted it) {
    if (it.getStatus() == com.schippernaasttilde.collab.events.ExportStatus.COMPLETED
        && it.getObjectKey() != null) {
      completeExport.handle(
          complete(
              CompleteExport.validateThenCreate(it.getExportId(), it.getObjectKey().toString())));
    } else {
      var error = it.getError() == null ? "" : it.getError().toString();
      failExport.handle(
          complete(
              FailExport.validateThenCreate(
                  it.getExportId(), error.isBlank() ? "No reason given" : error)));
    }
  }

  /** A message that misses something will not get better: it goes to the dead-letter topic. */
  private static <T> T complete(Validation<Seq<InvalidField>, T> command) {
    return command
        .toEither()
        .getOrElseThrow(fields -> new PoisonRecordException("Incomplete: " + fields));
  }
}
