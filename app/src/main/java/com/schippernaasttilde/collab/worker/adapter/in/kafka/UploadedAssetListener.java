package com.schippernaasttilde.collab.worker.adapter.in.kafka;

import com.schippernaasttilde.collab.events.AssetUploaded;
import com.schippernaasttilde.collab.shared.kafka.PoisonRecordException;
import com.schippernaasttilde.collab.worker.application.port.in.assetprocessing.ProcessAsset;
import com.schippernaasttilde.collab.worker.application.port.in.assetprocessing.ProcessAsset.UploadedFile;
import com.schippernaasttilde.collab.worker.domain.error.WorkerError;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

/** One file at a time per thread: a large one can take minutes. */
@Component
@Profile("worker")
class UploadedAssetListener {

  private static final String GROUP = "collab-worker-assets";

  private final ProcessAsset assets;

  UploadedAssetListener(ProcessAsset assets) {
    this.assets = assets;
  }

  @KafkaListener(
      topics = "collab.assets.v1",
      groupId = GROUP,
      concurrency = "${collab.worker.concurrency.assets}",
      properties = {
        "max.poll.interval.ms=600000",
        "connections.max.idle.ms=660000",
        "max.poll.records=1"
      })
  void process(ConsumerRecord<String, SpecificRecord> message) {
    if (message.value() instanceof AssetUploaded it) {
      assets
          .process(file(it))
          .getOrElseThrow(error ->
              switch (error) {
                case WorkerError.SourceObjectMissing(var key) ->
                    new PoisonRecordException("There is no object " + key);
                case WorkerError.InvalidInput other -> unexpected(other);
                case WorkerError.InvalidRequest other -> unexpected(other);
                case WorkerError.WorkspaceNotFound other -> unexpected(other);
              });
    }
  }

  private static PoisonRecordException unexpected(WorkerError error) {
    return new PoisonRecordException("Not an error of this job: " + error);
  }

  /** What we gave up on, after the retries. Otherwise the uploader waits for nothing. */
  @KafkaListener(topics = "collab.assets.v1.dlt", groupId = GROUP + "-dlt")
  void giveUp(
      ConsumerRecord<String, SpecificRecord> message,
      @Header(name = KafkaHeaders.DLT_ORIGINAL_CONSUMER_GROUP, required = false) byte[] group) {
    var ours = group != null && GROUP.equals(new String(group, StandardCharsets.UTF_8));
    if (ours && message.value() instanceof AssetUploaded it) {
      assets.giveUp(file(it));
    }
  }

  private static UploadedFile file(AssetUploaded it) {
    var actor = it.getHeader().getActorId();
    return new UploadedFile(
        it.getHeader().getWorkspaceId(),
        it.getAssetId(),
        it.getOwnerId(),
        it.getObjectKey().toString(),
        it.getContentType().toString(),
        switch (it.getOwnerType()) {
          case CHANNEL -> UploadedFile.Owner.CHANNEL;
          case DOCUMENT -> UploadedFile.Owner.DOCUMENT;
          case USER -> UploadedFile.Owner.USER;
        },
        it.getFileName().toString(),
        actor == null ? null : UUID.fromString(actor.toString()),
        it.getHeader().getOccurredAt());
  }
}
