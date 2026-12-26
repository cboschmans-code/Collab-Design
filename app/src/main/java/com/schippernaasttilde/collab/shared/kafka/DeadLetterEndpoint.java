package com.schippernaasttilde.collab.shared.kafka;

import com.schippernaasttilde.collab.shared.domain.DependencyUnavailable;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.apache.kafka.common.serialization.ByteArrayDeserializer;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.actuate.endpoint.annotation.Selector;
import org.springframework.boot.actuate.endpoint.annotation.WriteOperation;
import org.springframework.boot.actuate.endpoint.web.WebEndpointResponse;
import org.springframework.boot.actuate.endpoint.web.annotation.WebEndpoint;
import org.springframework.context.annotation.Profile;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.stereotype.Component;

/**
 * {@code POST /actuator/dlt/{topic}/replay} sends the dead letters of a topic to it again. On the
 * management port, which the ingress does not expose. Consumer groups that handled a record before
 * get it again too: they are idempotent.
 */
@Component
@Profile("worker")
@WebEndpoint(id = "dlt")
class DeadLetterEndpoint {

  private static final Logger LOG = LoggerFactory.getLogger(DeadLetterEndpoint.class);
  private static final String GROUP = "collab-worker-dlt-replay";
  private static final Pattern TOPIC = Pattern.compile("collab\\.[a-z-]+\\.v[0-9]+");
  private static final Duration PATIENCE = Duration.ofSeconds(30);
  private static final String ADDED_BY_US = "kafka_dlt-";

  private final ConsumerFactory<?, ?> consumers;
  private final ProducerFactory<?, ?> producers;

  DeadLetterEndpoint(ConsumerFactory<?, ?> consumers, ProducerFactory<?, ?> producers) {
    this.consumers = consumers;
    this.producers = producers;
  }

  @WriteOperation
  WebEndpointResponse<Map<String, Object>> act(@Selector String topic, @Selector String action) {
    if (!action.equals("replay") || !TOPIC.matcher(topic).matches()) {
      return new WebEndpointResponse<>(WebEndpointResponse.STATUS_NOT_FOUND);
    }
    var replayed = replay(topic);
    if (replayed < 0) {
      return new WebEndpointResponse<>(WebEndpointResponse.STATUS_NOT_FOUND);
    }
    LOG.info("Replayed {} dead letters of {}", replayed, topic);
    return new WebEndpointResponse<>(Map.of("replayed", replayed));
  }

  /**
   * Up to what is there now, so that a record which fails again does not go round forever. One at a
   * time: two replays at once would send everything twice.
   *
   * @return -1 when there is no such topic
   */
  private synchronized int replay(String topic) {
    var output = producer();
    try (var input = consumer()) {
      var partitions =
          input.partitionsFor(topic + ".dlt", PATIENCE).stream()
              .map(it -> new TopicPartition(it.topic(), it.partition()))
              .toList();
      if (partitions.isEmpty()) {
        return -1;
      }
      input.assign(partitions);
      var end = input.endOffsets(partitions);
      var letters = new KafkaTemplate<>(output);
      int replayed = 0;
      var lastProgress = Instant.now();
      while (partitions.stream().anyMatch(it -> input.position(it) < end.get(it))) {
        var sent = new ArrayList<Future<?>>();
        for (var it : input.poll(Duration.ofSeconds(1))) {
          sent.add(letters.send(original(topic, it)));
        }
        if (sent.isEmpty()) {
          if (lastProgress.plus(PATIENCE).isBefore(Instant.now())) {
            throw new DependencyUnavailable("Kafka", null);
          }
          continue;
        }
        for (var it : sent) {
          it.get(PATIENCE.toSeconds(), TimeUnit.SECONDS);
        }
        input.commitSync();
        replayed += sent.size();
        lastProgress = Instant.now();
      }
      return replayed;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new DependencyUnavailable("Kafka", e);
    } catch (ExecutionException | TimeoutException e) {
      throw new DependencyUnavailable("Kafka", e);
    } finally {
      output.destroy();
    }
  }

  /** The key decides the partition, so the record keeps its place among those with that key. */
  private static ProducerRecord<byte[], byte[]> original(
      String topic, ConsumerRecord<byte[], byte[]> letter) {
    var headers = new RecordHeaders();
    for (Header it : letter.headers()) {
      if (!it.key().startsWith(ADDED_BY_US)) {
        headers.add(it);
      }
    }
    return new ProducerRecord<>(topic, null, letter.key(), letter.value(), headers);
  }

  private Consumer<byte[], byte[]> consumer() {
    var config = new HashMap<>(consumers.getConfigurationProperties());
    config.put(ConsumerConfig.GROUP_ID_CONFIG, GROUP);
    config.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
    config.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
    config.put(ConsumerConfig.ALLOW_AUTO_CREATE_TOPICS_CONFIG, false);
    config.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class);
    config.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, ByteArrayDeserializer.class);
    return new DefaultKafkaConsumerFactory<byte[], byte[]>(config).createConsumer();
  }

  private DefaultKafkaProducerFactory<byte[], byte[]> producer() {
    var config = new HashMap<>(producers.getConfigurationProperties());
    config.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class);
    config.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class);
    return new DefaultKafkaProducerFactory<>(config);
  }
}
