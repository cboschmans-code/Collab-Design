package com.schippernaasttilde.collab.shared.metrics;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** The outbox backlog. Every instance reports the same totals, so read them with max, not sum. */
@Component
class OutboxMetrics {

  private record Backlog(long records, double oldestSeconds) {}

  private final JdbcClient jdbc;
  private volatile Backlog backlog = new Backlog(0, 0);

  OutboxMetrics(JdbcClient jdbc, MeterRegistry meters) {
    this.jdbc = jdbc;
    Gauge.builder("collab.outbox.unsent.records", () -> backlog.records())
        .description("Events that have not reached Kafka yet")
        .register(meters);
    Gauge.builder("collab.outbox.oldest.unsent", () -> backlog.oldestSeconds())
        .description("Age of the oldest event that has not reached Kafka yet")
        .baseUnit("seconds")
        .register(meters);
  }

  @Scheduled(fixedDelayString = "PT15S")
  void measure() {
    backlog =
        jdbc.sql(
                """
                select count(*) as records,
                       coalesce(extract(epoch from now() - min(created_at)), 0) as oldest_seconds
                from modulith.outbox_record
                where status <> 'COMPLETED'
                """)
            .query(Backlog.class)
            .single();
  }
}
