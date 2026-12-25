package com.schippernaasttilde.collab.shared.scheduling;

import java.time.Duration;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.context.annotation.Profile;
import org.springframework.modulith.events.CompletedEventPublications;
import org.springframework.modulith.events.FailedEventPublications;
import org.springframework.modulith.events.ResubmissionOptions;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Resubmits events that did not reach their listener or Kafka, and removes old completed ones.
 * Publications that hang count as failed after the staleness times in application.yml.
 */
@Component
@Profile("app")
class EventPublicationMaintenance {

  private static final Duration KEEP_COMPLETED = Duration.ofDays(7);

  private final FailedEventPublications failed;
  private final CompletedEventPublications completed;

  EventPublicationMaintenance(
      FailedEventPublications failed, CompletedEventPublications completed) {
    this.failed = failed;
    this.completed = completed;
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
  }
}
