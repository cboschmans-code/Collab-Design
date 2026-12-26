package com.schippernaasttilde.collab.shared.kafka;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.listener.ConsumerAwareRecordRecoverer;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.BackOffExecution;

/** For every listener: three more attempts, then the dead-letter topic. */
@Configuration(proxyBeanMethods = false)
class KafkaListenerConfiguration {

  private static final Logger LOG = LoggerFactory.getLogger(KafkaListenerConfiguration.class);
  private static final String DEAD_LETTERS = ".dlt";
  private static final long[] RETRY_AFTER_MS = {1_000, 5_000, 30_000};

  @Bean
  DefaultErrorHandler kafkaErrorHandler(
      KafkaTemplate<?, ?> records, ProducerFactory<?, ?> producers, MeterRegistry meters) {
    var templates = new LinkedHashMap<Class<?>, KafkaOperations<?, ?>>();
    // A record that cannot be read goes on as the bytes it was.
    templates.put(byte[].class, bytesTemplate(producers));
    templates.put(Object.class, records);
    var deadLetters =
        new DeadLetterPublishingRecoverer(
            templates,
            (record, e) -> new TopicPartition(record.topic() + DEAD_LETTERS, record.partition()));
    ConsumerAwareRecordRecoverer recoverer =
        (record, consumer, e) -> {
          if (record.topic().endsWith(DEAD_LETTERS)) {
            LOG.error("Skipped a record of {} that nobody can handle", record.topic(), e);
            return;
          }
          LOG.error("Gave up on a record of {}", record.topic(), e);
          deadLetters.accept(record, consumer, e);
          deadLetterCount(meters, record.topic()).increment();
        };
    var handler = new DefaultErrorHandler(recoverer, KafkaListenerConfiguration::retries);
    handler.addNotRetryableExceptions(PoisonRecordException.class);
    return handler;
  }

  /** Starts every count at 0: Prometheus does not see the first of a counter that is new. */
  @Bean
  ApplicationListener<ApplicationReadyEvent> deadLetterCounts(
      KafkaListenerEndpointRegistry listeners, MeterRegistry meters) {
    return ready -> {
      for (var container : listeners.getListenerContainers()) {
        for (var topic : container.getContainerProperties().getTopics()) {
          if (!topic.endsWith(DEAD_LETTERS)) {
            deadLetterCount(meters, topic);
          }
        }
      }
    };
  }

  private static Counter deadLetterCount(MeterRegistry meters, String topic) {
    return Counter.builder("worker.dlt.messages")
        .description("Records that went to the dead-letter topic")
        .tag("topic", topic)
        .register(meters);
  }

  private static <K, V> KafkaTemplate<K, byte[]> bytesTemplate(ProducerFactory<K, V> producers) {
    @SuppressWarnings("unchecked") // the override below makes it true
    var bytes =
        (ProducerFactory<K, byte[]>)
            producers.copyWithConfigurationOverride(
                Map.of(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, ByteArraySerializer.class));
    return new KafkaTemplate<>(bytes);
  }

  private static BackOffExecution retries() {
    var attempt = new AtomicInteger();
    return () -> {
      var next = attempt.getAndIncrement();
      return next < RETRY_AFTER_MS.length ? RETRY_AFTER_MS[next] : BackOffExecution.STOP;
    };
  }
}
