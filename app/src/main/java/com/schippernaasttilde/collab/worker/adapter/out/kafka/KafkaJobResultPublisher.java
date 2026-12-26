package com.schippernaasttilde.collab.worker.adapter.out.kafka;

import com.schippernaasttilde.collab.events.AssetProcessed;
import com.schippernaasttilde.collab.events.EventHeader;
import com.schippernaasttilde.collab.events.ExportCompleted;
import com.schippernaasttilde.collab.events.ExportStatus;
import com.schippernaasttilde.collab.events.ScanStatus;
import com.schippernaasttilde.collab.events.ThumbnailCreated;
import com.schippernaasttilde.collab.shared.domain.DependencyUnavailable;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.JobResultPublisher;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.RenderResultPublisher;
import com.schippernaasttilde.collab.worker.domain.model.assetprocessing.ImageSize;
import com.schippernaasttilde.collab.worker.domain.model.assetprocessing.ProcessedAsset;
import com.schippernaasttilde.collab.worker.domain.model.canvasrender.DueThumbnail;
import com.schippernaasttilde.collab.worker.domain.model.canvasrender.RequestedExport;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.avro.specific.SpecificRecord;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
@Profile("worker")
class KafkaJobResultPublisher implements JobResultPublisher, RenderResultPublisher {

  private static final String TOPIC = "collab.jobs-results.v1";
  private static final long TIMEOUT_SECONDS = 30;

  private final KafkaTemplate<String, SpecificRecord> kafka;
  private final IdGenerator ids;
  private final Clock clock;

  KafkaJobResultPublisher(
      KafkaTemplate<String, SpecificRecord> kafka, IdGenerator ids, Clock clock) {
    this.kafka = kafka;
    this.ids = ids;
    this.clock = clock;
  }

  @Override
  public void publish(ProcessedAsset it) {
    send(
        it.ownerId(),
        new AssetProcessed(
            header(it.workspaceId()),
            it.assetId(),
            ScanStatus.valueOf(it.outcome().name()),
            List.copyOf(it.thumbnailKeys()),
            it.size().map(ImageSize::width).orElse(null),
            it.size().map(ImageSize::height).orElse(null),
            it.sha256().orElse(null),
            it.contentType().orElse(null)));
  }

  @Override
  public void thumbnailCreated(DueThumbnail it, long version, String key) {
    send(
        it.documentId(),
        new ThumbnailCreated(header(it.workspaceId()), it.documentId(), version, key));
  }

  @Override
  public void exportCompleted(RequestedExport it) {
    send(it.documentId(), completed(it, ExportStatus.COMPLETED, it.key(), null));
  }

  @Override
  public void exportFailed(RequestedExport it, String reason) {
    send(it.documentId(), completed(it, ExportStatus.FAILED, null, reason));
  }

  private ExportCompleted completed(
      RequestedExport it, ExportStatus status, String key, String error) {
    return new ExportCompleted(
        header(it.workspaceId()), it.exportId(), it.documentId(), status, key, error);
  }

  private EventHeader header(UUID workspaceId) {
    return new EventHeader(ids.next(), clock.instant(), workspaceId, null);
  }

  private void send(UUID key, SpecificRecord result) {
    try {
      kafka.send(TOPIC, key.toString(), result).get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new DependencyUnavailable("Kafka", e);
    } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
      throw new DependencyUnavailable("Kafka", e);
    }
  }
}
