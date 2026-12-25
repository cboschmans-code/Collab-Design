package com.schippernaasttilde.collab.shared.health;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.health.contributor.AbstractHealthIndicator;
import org.springframework.boot.health.contributor.Health;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.stereotype.Component;

/** Spring Boot has no Kafka health check, and readiness has to include Kafka. */
@Component("kafkaHealthIndicator")
class KafkaHealthIndicator extends AbstractHealthIndicator implements DisposableBean {

  private static final int TIMEOUT_MS = 2_000;

  private final KafkaAdmin kafkaAdmin;
  private Admin client;

  KafkaHealthIndicator(KafkaAdmin kafkaAdmin) {
    super("Kafka is not reachable");
    this.kafkaAdmin = kafkaAdmin;
  }

  @Override
  protected void doHealthCheck(Health.Builder builder) throws Exception {
    var nodes = client().describeCluster().nodes().get(TIMEOUT_MS, TimeUnit.MILLISECONDS);
    builder.up().withDetail("nodes", nodes.size());
  }

  private synchronized Admin client() {
    if (client == null) {
      var config = new HashMap<>(kafkaAdmin.getConfigurationProperties());
      config.putAll(
          Map.of(
              AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG, TIMEOUT_MS,
              AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG, TIMEOUT_MS));
      client = Admin.create(config);
    }
    return client;
  }

  @Override
  public synchronized void destroy() {
    if (client != null) {
      client.close();
    }
  }
}
