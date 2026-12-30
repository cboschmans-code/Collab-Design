package com.schippernaasttilde.collab.worker.adapter.in.kafka;

import static com.schippernaasttilde.collab.worker.adapter.in.kafka.Commands.complete;

import com.schippernaasttilde.collab.events.AssetUploaded;
import com.schippernaasttilde.collab.shared.kafka.PoisonRecordException;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure.InvalidField;
import com.schippernaasttilde.collab.worker.application.port.in.assetprocessing.GiveUpOnAssetUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.assetprocessing.GiveUpOnAssetUseCase.GiveUpOnAsset;
import com.schippernaasttilde.collab.worker.application.port.in.assetprocessing.ProcessAssetUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.assetprocessing.ProcessAssetUseCase.ProcessAsset;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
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

  private final ProcessAssetUseCase processAsset;
  private final GiveUpOnAssetUseCase giveUpOnAsset;

  UploadedAssetListener(ProcessAssetUseCase processAsset, GiveUpOnAssetUseCase giveUpOnAsset) {
    this.processAsset = processAsset;
    this.giveUpOnAsset = giveUpOnAsset;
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
      processAsset
          .handle(complete(file(it)))
          .getOrElseThrow(failure ->
              switch (failure) {
                case WorkerFailure.SourceObjectMissing(var key) ->
                    new PoisonRecordException("There is no object " + key);
                case WorkerFailure.InvalidRequest other -> unexpected(other);
                case WorkerFailure.WorkspaceNotFound other -> unexpected(other);
              });
    }
  }

  private static PoisonRecordException unexpected(WorkerFailure failure) {
    return new PoisonRecordException("Not an error of this job: " + failure);
  }

  /** What we gave up on, after the retries. Otherwise the uploader waits for nothing. */
  @KafkaListener(topics = "collab.assets.v1.dlt", groupId = GROUP + "-dlt")
  void giveUp(
      ConsumerRecord<String, SpecificRecord> message,
      @Header(name = KafkaHeaders.DLT_ORIGINAL_CONSUMER_GROUP, required = false) byte[] group) {
    var ours = group != null && GROUP.equals(new String(group, StandardCharsets.UTF_8));
    if (ours && message.value() instanceof AssetUploaded it) {
      giveUpOnAsset.handle(
          new GiveUpOnAsset(it.getHeader().getWorkspaceId(), it.getAssetId(), it.getOwnerId()));
    }
  }

  private static Validation<Seq<InvalidField>, ProcessAsset> file(AssetUploaded it) {
    var actor = it.getHeader().getActorId();
    return ProcessAsset.validateThenCreate(
        it.getHeader().getWorkspaceId(),
        it.getAssetId(),
        it.getOwnerId(),
        it.getObjectKey().toString(),
        it.getContentType().toString(),
        switch (it.getOwnerType()) {
          case CHANNEL -> ProcessAsset.Owner.CHANNEL;
          case DOCUMENT -> ProcessAsset.Owner.DOCUMENT;
          case USER -> ProcessAsset.Owner.USER;
        },
        it.getFileName().toString(),
        actor == null ? null : UUID.fromString(actor.toString()),
        it.getHeader().getOccurredAt());
  }
}
