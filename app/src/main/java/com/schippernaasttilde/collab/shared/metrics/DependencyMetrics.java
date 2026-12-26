package com.schippernaasttilde.collab.shared.metrics;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.HashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.kafka.clients.MetadataRecoveryStrategy;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * {@code collab.dependency.up}: 1 when this instance reaches Redis or Kafka, 0 when it does not.
 * Readiness ignores both, so the alerts in deploy/helm/collab-env/files/alerts.yaml are the only
 * signal that one is down.
 */
@Component
class DependencyMetrics implements DisposableBean {

  private static final Logger LOG = LoggerFactory.getLogger(DependencyMetrics.class);
  private static final int TIMEOUT_MS = 2_000;

  private final RedisConnectionFactory redis;
  private final KafkaAdmin kafkaAdmin;
  private final AtomicInteger redisUp;
  private final AtomicInteger kafkaUp;
  private Admin kafka;

  DependencyMetrics(RedisConnectionFactory redis, KafkaAdmin kafkaAdmin, MeterRegistry meters) {
    this.redis = redis;
    this.kafkaAdmin = kafkaAdmin;
    this.redisUp = gauge("redis", meters);
    this.kafkaUp = gauge("kafka", meters);
  }

  @Scheduled(fixedDelayString = "PT15S")
  void check() {
    record("Redis", redisUp, this::pingRedis);
    record("Kafka", kafkaUp, this::describeKafka);
  }

  private void pingRedis() {
    try (var connection = redis.getConnection()) {
      connection.ping();
    }
  }

  private void describeKafka() throws Exception {
    if (kafka == null) {
      var config = new HashMap<>(kafkaAdmin.getConfigurationProperties());
      config.put(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, TIMEOUT_MS);
      config.put(AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, TIMEOUT_MS);
      // The default starts over without a pause while no broker answers, and logs every time.
      config.put(
          AdminClientConfig.METADATA_RECOVERY_STRATEGY_CONFIG, MetadataRecoveryStrategy.NONE.name);
      kafka = Admin.create(config);
    }
    try {
      kafka.describeCluster().nodes().get(TIMEOUT_MS, TimeUnit.MILLISECONDS);
    } catch (Exception e) {
      // The next check looks up the brokers again: they may have new addresses.
      kafka.close(Duration.ZERO);
      kafka = null;
      throw e;
    }
  }

  /** Logs changes only: a check that repeats every 15 seconds would flood the log. */
  private static void record(String name, AtomicInteger up, Check check) {
    try {
      check.run();
      if (up.getAndSet(1) == 0) {
        LOG.info("{} is reachable", name);
      }
    } catch (Exception e) {
      if (up.getAndSet(0) != 0) {
        LOG.warn("{} is not reachable: {}", name, e.toString());
      }
    }
  }

  private static AtomicInteger gauge(String dependency, MeterRegistry meters) {
    var up = new AtomicInteger(-1); // not checked yet
    Gauge.builder("collab.dependency.up", up, it -> it.get() < 0 ? Double.NaN : it.get())
        .description("Whether this instance reaches the dependency")
        .tag("dependency", dependency)
        .register(meters);
    return up;
  }

  @Override
  public void destroy() {
    if (kafka != null) {
      kafka.close();
    }
  }

  private interface Check {
    void run() throws Exception;
  }
}
