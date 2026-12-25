package com.schippernaasttilde.collab.shared.scheduling;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.schippernaasttilde.collab.PostgresTest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.Externalized;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;

/** Short producer timeouts and retry delays; everything else is the production configuration. */
@SpringBootTest(
    properties = {
      "spring.kafka.producer.value-serializer="
          + "org.springframework.kafka.support.serializer.JacksonJsonSerializer",
      "spring.kafka.producer.properties.max.block.ms=500",
      "spring.kafka.producer.properties.request.timeout.ms=400",
      "spring.kafka.producer.properties.delivery.timeout.ms=500",
      "spring.kafka.producer.properties.linger.ms=0",
      "namastack.outbox.polling.fixed.interval=100ms",
      "namastack.outbox.retry.exponential.initial-delay=50ms",
      "namastack.outbox.retry.exponential.max-delay=100ms"
    })
@PostgresTest
@Testcontainers
class OutboxTests {

  private static final String TOPIC = "collab.test.v1";

  @Container static final KafkaContainer kafka = new KafkaContainer("apache/kafka:4.4.0");

  @DynamicPropertySource
  static void kafka(DynamicPropertyRegistry registry) {
    registry.add("KAFKA_BOOTSTRAP", kafka::getBootstrapServers);
  }

  @Externalized(TOPIC + "::#{#this.key()}")
  record Probe(String key, int number) {}

  @Autowired ApplicationEventPublisher events;
  @Autowired TransactionTemplate transaction;
  @Autowired JdbcClient jdbc;

  @Test
  void sendsCommittedEventsInOrder() {
    var key = UUID.randomUUID().toString();

    publish(key, 1, 2, 3);

    assertThat(receive(key, 3)).containsExactly(1, 2, 3);
  }

  @Test
  void forgetsEventsOfARolledBackTransaction() {
    var key = UUID.randomUUID().toString();

    transaction.executeWithoutResult(status -> {
      events.publishEvent(new Probe(key, 1));
      assertThat(stored(key)).isEqualTo(1);
      status.setRollbackOnly();
    });

    assertThat(stored(key)).isZero();
  }

  @Test
  void keepsTryingWhileKafkaIsDown() {
    var key = UUID.randomUUID().toString();
    var docker = DockerClientFactory.instance().client();
    docker.pauseContainerCmd(kafka.getContainerId()).exec();
    try {
      publish(key, 1, 2);

      // More failures than Namastack's default of 3 retries, after which it gives up.
      await().atMost(Duration.ofSeconds(40)).until(() -> failures(key) > 5);
    } finally {
      docker.unpauseContainerCmd(kafka.getContainerId()).exec();
    }

    // Delivery is at least once: an attempt that timed out may still have arrived.
    assertThat(receive(key, 2).stream().distinct()).containsExactly(1, 2);
  }

  private void publish(String key, int... numbers) {
    transaction.executeWithoutResult(status -> {
      for (int number : numbers) {
        events.publishEvent(new Probe(key, number));
      }
    });
  }

  private int stored(String key) {
    return count("select count(*) from modulith.outbox_record where record_key = :key", key);
  }

  private int failures(String key) {
    return count(
        "select max(failure_count) from modulith.outbox_record where record_key = :key", key);
  }

  private int count(String sql, String key) {
    return jdbc.sql(sql).param("key", key).query(Integer.class).single();
  }

  /** Reads the topic until it holds {@code expected} different events with this key. */
  private List<Integer> receive(String key, int expected) {
    var numbers = new ArrayList<Integer>();
    var config =
        Map.<String, Object>of(
            "bootstrap.servers", kafka.getBootstrapServers(),
            "group.id", UUID.randomUUID().toString(),
            "auto.offset.reset", "earliest");
    try (var consumer =
        new KafkaConsumer<>(config, new StringDeserializer(), new StringDeserializer())) {
      consumer.subscribe(List.of(TOPIC));
      await()
          .atMost(Duration.ofSeconds(30))
          .until(() -> {
            for (var message : consumer.poll(Duration.ofMillis(200))) {
              if (key.equals(message.key())) {
                numbers.add(
                    Integer.valueOf(
                        message.value().replaceAll(".*\"number\":", "").replaceAll("\\D", "")));
              }
            }
            return numbers.stream().distinct().count() == expected;
          });
    }
    return numbers;
  }
}
