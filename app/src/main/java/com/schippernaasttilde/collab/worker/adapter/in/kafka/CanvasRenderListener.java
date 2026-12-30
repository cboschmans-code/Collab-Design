package com.schippernaasttilde.collab.worker.adapter.in.kafka;

import static com.schippernaasttilde.collab.worker.adapter.in.kafka.Commands.complete;

import com.schippernaasttilde.collab.events.CanvasUpdated;
import com.schippernaasttilde.collab.events.ExportRequested;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure.InvalidField;
import com.schippernaasttilde.collab.worker.application.port.in.canvasrender.GiveUpOnExportUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.canvasrender.GiveUpOnExportUseCase.GiveUpOnExport;
import com.schippernaasttilde.collab.worker.application.port.in.canvasrender.RenderExportUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.canvasrender.RenderExportUseCase.RenderExport;
import com.schippernaasttilde.collab.worker.application.port.in.canvasrender.ScheduleThumbnailUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.canvasrender.ScheduleThumbnailUseCase.ScheduleThumbnail;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
import java.nio.charset.StandardCharsets;
import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

/**
 * Exports are made here, because someone waits for them. Thumbnails are only noted, so that they
 * never hold up an export.
 */
@Component
@Profile("worker")
class CanvasRenderListener {

  private static final String GROUP = "collab-worker-canvas";

  private final ScheduleThumbnailUseCase scheduleThumbnail;
  private final RenderExportUseCase renderExport;
  private final GiveUpOnExportUseCase giveUpOnExport;

  CanvasRenderListener(
      ScheduleThumbnailUseCase scheduleThumbnail,
      RenderExportUseCase renderExport,
      GiveUpOnExportUseCase giveUpOnExport) {
    this.scheduleThumbnail = scheduleThumbnail;
    this.renderExport = renderExport;
    this.giveUpOnExport = giveUpOnExport;
  }

  @KafkaListener(
      topics = "collab.canvas.v1",
      groupId = GROUP,
      concurrency = "${collab.worker.concurrency.canvas}",
      properties = {
        "max.poll.interval.ms=600000",
        "connections.max.idle.ms=660000",
        "max.poll.records=1"
      })
  void render(ConsumerRecord<String, SpecificRecord> message) {
    switch (message.value()) {
      // Version 0 is a new canvas. Its first drawing should not have to wait for a minute.
      case CanvasUpdated it when it.getSnapshotVersion() > 0 ->
          scheduleThumbnail.handle(
              new ScheduleThumbnail(it.getHeader().getWorkspaceId(), it.getDocumentId()));
      case ExportRequested it -> renderExport.handle(complete(export(it)));
      case null, default -> {
        // Changes nothing about how a canvas looks.
      }
    }
  }

  /** What we gave up on, after the retries. */
  @KafkaListener(topics = "collab.canvas.v1.dlt", groupId = GROUP + "-dlt")
  void giveUp(
      ConsumerRecord<String, SpecificRecord> message,
      @Header(name = KafkaHeaders.DLT_ORIGINAL_CONSUMER_GROUP, required = false) byte[] group) {
    var ours = group != null && GROUP.equals(new String(group, StandardCharsets.UTF_8));
    if (ours && message.value() instanceof ExportRequested it) {
      giveUpOnExport.handle(
          new GiveUpOnExport(
              it.getHeader().getWorkspaceId(), it.getExportId(), it.getDocumentId()));
    }
  }

  private static Validation<Seq<InvalidField>, RenderExport> export(ExportRequested it) {
    return RenderExport.validateThenCreate(
        it.getHeader().getWorkspaceId(),
        it.getExportId(),
        it.getDocumentId(),
        it.getSnapshotVersion(),
        switch (it.getFormat()) {
          case png -> RenderExport.Format.PNG;
          case pdf -> RenderExport.Format.PDF;
        },
        it.getPageId() == null ? null : it.getPageId().toString(),
        it.getScale(),
        it.getRequestedBy());
  }
}
