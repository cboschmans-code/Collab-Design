package com.schippernaasttilde.collab.worker.adapter.out.persistence;

import com.schippernaasttilde.collab.worker.application.port.out.retention.OwnRecords;
import com.schippernaasttilde.collab.worker.application.port.out.search.SearchIndex;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Profile("worker")
class JdbcOwnRecords implements OwnRecords {

  private final JdbcClient jdbc;
  private final SearchIndex search;
  private final Clock clock;

  JdbcOwnRecords(JdbcClient jdbc, SearchIndex search, Clock clock) {
    this.jdbc = jdbc;
    this.search = search;
    this.clock = clock;
  }

  @Override
  public int deleteNotificationsBefore(Instant cutoff) {
    return jdbc.sql("delete from worker.notifications where created_at < ?")
        .param(cutoff.atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public int deleteProcessedEventsBefore(Instant cutoff) {
    return jdbc.sql("delete from worker.processed_events where processed_at < ?")
        .param(cutoff.atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  public int deleteSearchRemovalsBefore(Instant cutoff) {
    return jdbc.sql("delete from worker.search_removals where removed_at < ?")
        .param(cutoff.atOffset(ZoneOffset.UTC))
        .update();
  }

  @Override
  @Transactional
  public void deleteWorkspace(UUID workspaceId) {
    // Also remembers it, so that an old event that is replayed brings nothing back.
    search.remove(workspaceId, clock.instant());
    jdbc.sql("delete from worker.notifications where workspace_id = ?").param(workspaceId).update();
  }
}
