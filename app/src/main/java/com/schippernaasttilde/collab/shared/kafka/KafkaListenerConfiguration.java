package com.schippernaasttilde.collab.shared.kafka;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.ByteArraySerializer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaOperations;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.BackOffExecution;

/** For every listener: three more attempts, then the dead-letter topic. */
@Configuration(proxyBeanMethods = false)
class KafkaListenerConfiguration {

  private static final long[] RETRY_AFTER_MS = {1_000, 5_000, 30_000};

  @Bean
  DefaultErrorHandler kafkaErrorHandler(
      KafkaTemplate<?, ?> records, ProducerFactory<?, ?> producers) {
    var templates = new LinkedHashMap<Class<?>, KafkaOperations<?, ?>>();
    // A record that cannot be read goes on as the bytes it was.
    templates.put(byte[].class, bytesTemplate(producers));
    templates.put(Object.class, records);
    var deadLetters =
        new DeadLetterPublishingRecoverer(
            templates,
            (record, e) -> new TopicPartition(record.topic() + ".dlt", record.partition()));
    return new DefaultErrorHandler(deadLetters, KafkaListenerConfiguration::retries);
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
