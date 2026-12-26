package com.schippernaasttilde.collab.worker.adapter.out.persistence;

import com.schippernaasttilde.collab.worker.application.port.out.notify.ProcessedEvents;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
@Profile("worker")
class JdbcProcessedEvents implements ProcessedEvents {

  private final JdbcClient jdbc;

  JdbcProcessedEvents(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  @Override
  public boolean contains(String consumerGroup, UUID eventId) {
    return jdbc.sql(
            """
            select exists (
              select 1 from worker.processed_events where consumer_group = ? and event_id = ?)
            """)
        .params(consumerGroup, eventId)
        .query(Boolean.class)
        .single();
  }

  @Override
  public void add(String consumerGroup, UUID eventId, Instant at) {
    jdbc.sql(
            """
            insert into worker.processed_events (consumer_group, event_id, processed_at)
            values (?, ?, ?) on conflict do nothing
            """)
        .params(consumerGroup, eventId, at.atOffset(ZoneOffset.UTC))
        .update();
  }
}
