package com.schippernaasttilde.collab.shared.metrics;

import static org.assertj.core.api.Assertions.assertThat;

import com.schippernaasttilde.collab.PostgresTest;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Neither Redis nor Kafka is running here. */
@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest
@PostgresTest
class MetricsTests {

  @Autowired MeterRegistry meters;

  @Test
  void reportsUnreachableDependencies(@Autowired DependencyMetrics metrics, CapturedOutput output) {
    metrics.check();

    assertThat(gauge("collab.dependency.up", "dependency", "redis")).isZero();
    assertThat(gauge("collab.dependency.up", "dependency", "kafka")).isZero();
    assertThat(output.getOut().lines().filter(it -> it.contains("AdminMetadataManager")))
        .as("a client that starts over without a pause")
        .hasSizeLessThan(20);
  }

  @Test
  void measuresOnlyUnsentEvents(@Autowired OutboxMetrics metrics, @Autowired JdbcClient jdbc) {
    // A partition that no instance owns, and a retry far away, keep the outbox off these records.
    jdbc.sql(
            """
            insert into modulith.outbox_record (id, status, record_key, record_type, payload,
              created_at, failure_count, next_retry_at, partition_no, handler_id)
            values ('sent', 'COMPLETED', 'k', 't', '{}', now() - interval '1 day', 0, now(), -1, 'h'),
                   ('unsent', 'NEW', 'k', 't', '{}', now() - interval '10 minutes', 0,
                    now() + interval '1 day', -1, 'h')
            """)
        .update();
    try {
      metrics.measure();

      assertThat(gauge("collab.outbox.unsent.records")).isEqualTo(1);
      assertThat(gauge("collab.outbox.oldest.unsent")).isBetween(600.0, 660.0);
    } finally {
      jdbc.sql("delete from modulith.outbox_record where partition_no = -1").update();
    }
  }

  private double gauge(String name, String... tags) {
    return meters.get(name).tags(tags).gauge().value();
  }
}
