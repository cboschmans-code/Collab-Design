package com.schippernaasttilde.collab.assets.adapter.in.kafka;

import com.schippernaasttilde.collab.assets.application.port.in.RecordProcessing;
import com.schippernaasttilde.collab.assets.application.port.in.RecordProcessing.Processed;
import org.apache.avro.specific.SpecificRecord;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** Its own group: Canvas reads other records from the same topic. */
@Component
@Profile("app")
class AssetProcessedListener {

  private static final Logger LOG = LoggerFactory.getLogger(AssetProcessedListener.class);

  private final RecordProcessing processing;

  AssetProcessedListener(RecordProcessing processing) {
    this.processing = processing;
  }

  @KafkaListener(topics = "collab.jobs-results.v1", groupId = "collab-app-jobs-results-assets")
  void on(ConsumerRecord<String, SpecificRecord> message) {
    if (message.value() instanceof com.schippernaasttilde.collab.events.AssetProcessed it) {
      processing
          .applyResult(
              new Processed(
                  it.getAssetId(),
                  it.getScanStatus().name(),
                  it.getThumbnailKeys().stream().map(CharSequence::toString).toList(),
                  it.getWidth(),
                  it.getHeight(),
                  text(it.getSha256()),
                  text(it.getDetectedContentType())))
          // Trying again would give the same answer.
          .peekLeft(error -> LOG.warn("Ignored a scan result: {}", error));
    }
  }

  private static String text(CharSequence value) {
    return value == null ? null : value.toString();
  }
}
