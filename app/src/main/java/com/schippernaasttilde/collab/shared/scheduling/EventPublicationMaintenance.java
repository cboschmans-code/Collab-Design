package com.schippernaasttilde.collab.shared.scheduling;

import java.time.Clock;
import java.time.Duration;
import java.time.ZoneOffset;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.CompletedEventPublications;
import org.springframework.modulith.events.FailedEventPublications;
import org.springframework.modulith.events.ResubmissionOptions;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Resubmits events that did not reach their module listener, and removes old completed ones.
 * Publications that hang count as failed after the staleness times in application.yml. The outbox
 * retries events for Kafka by itself, but keeps the ones it has sent.
 */
@Component
@Profile("app")
class EventPublicationMaintenance {

  private static final Duration KEEP_COMPLETED = Duration.ofDays(7);

  private final FailedEventPublications failed;
  private final CompletedEventPublications completed;
  private final JdbcClient jdbc;
  private final Clock clock;

  EventPublicationMaintenance(
      FailedEventPublications failed,
      CompletedEventPublications completed,
      JdbcClient jdbc,
      Clock clock) {
    this.failed = failed;
    this.completed = completed;
    this.jdbc = jdbc;
    this.clock = clock;
  }

  @Scheduled(fixedDelayString = "PT60S", initialDelayString = "PT60S")
  @SchedulerLock(name = "events-resubmit")
  void resubmitFailed() {
    failed.resubmit(ResubmissionOptions.defaults());
  }

  @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT5M")
  @SchedulerLock(name = "events-delete-completed")
  void deleteCompleted() {
    completed.deletePublicationsOlderThan(KEEP_COMPLETED);
    jdbc.sql(
            "delete from modulith.outbox_record where status = 'COMPLETED' and completed_at < :before")
        .param("before", clock.instant().minus(KEEP_COMPLETED).atOffset(ZoneOffset.UTC))
        .update();
  }
}
