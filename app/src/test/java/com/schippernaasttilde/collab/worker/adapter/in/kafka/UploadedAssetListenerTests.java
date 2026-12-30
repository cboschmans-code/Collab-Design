package com.schippernaasttilde.collab.worker.adapter.in.kafka;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.schippernaasttilde.collab.events.AssetOwnerType;
import com.schippernaasttilde.collab.events.AssetUploaded;
import com.schippernaasttilde.collab.events.EventHeader;
import com.schippernaasttilde.collab.shared.kafka.PoisonRecordException;
import com.schippernaasttilde.collab.worker.application.port.in.assetprocessing.GiveUpOnAssetUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.assetprocessing.GiveUpOnAssetUseCase.GiveUpOnAsset;
import com.schippernaasttilde.collab.worker.application.port.in.assetprocessing.ProcessAssetUseCase;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.UUID;
import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.Test;

class UploadedAssetListenerTests {

  private final ProcessAssetUseCase processAsset = mock();
  private final GiveUpOnAssetUseCase giveUpOnAsset = mock();
  private final UploadedAssetListener listener =
      new UploadedAssetListener(processAsset, giveUpOnAsset);

  private final UUID workspace = UUID.randomUUID();
  private final UUID asset = UUID.randomUUID();
  private final UUID channel = UUID.randomUUID();

  /** Trying again cannot help, but the uploader still has to hear that it failed. */
  @Test
  void givesUpOnAnIncompleteEvent() {
    var event =
        AssetUploaded.newBuilder()
            .setHeader(
                EventHeader.newBuilder()
                    .setEventId(UUID.randomUUID())
                    .setOccurredAt(Instant.parse("2026-12-30T10:00:00Z"))
                    .setWorkspaceId(workspace)
                    .setActorId(null)
                    .build())
            .setAssetId(asset)
            .setOwnerType(AssetOwnerType.CHANNEL)
            .setOwnerId(channel)
            .setObjectKey("key")
            .setFileName(" ")
            .setContentType("image/png")
            .setSizeBytes(1)
            .build();
    var message = new ConsumerRecord<String, SpecificRecord>("topic", 0, 0, "key", event);

    assertThatThrownBy(() -> listener.process(message))
        .isInstanceOf(PoisonRecordException.class)
        .hasMessageContaining("FILE_NAME");
    verifyNoInteractions(processAsset);

    listener.giveUp(message, "collab-worker-assets".getBytes(StandardCharsets.UTF_8));
    verify(giveUpOnAsset).handle(new GiveUpOnAsset(workspace, asset, channel));
  }
}
