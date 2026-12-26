package com.schippernaasttilde.collab.worker.adapter.in.scheduling;

import com.schippernaasttilde.collab.worker.application.port.in.retention.RunRetention;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("worker")
class RetentionJobs {

  private final RunRetention retention;

  RetentionJobs(RunRetention retention) {
    this.retention = retention;
  }

  @Scheduled(cron = "${collab.worker.retention.cron}", zone = "Europe/Brussels")
  @SchedulerLock(name = "worker-retention", lockAtMostFor = "PT4H", lockAtLeastFor = "PT5M")
  void daily() {
    retention.runDaily();
  }

  @Scheduled(cron = "0 10 * * * *")
  @SchedulerLock(name = "worker-clean-up", lockAtMostFor = "PT50M", lockAtLeastFor = "PT1M")
  void hourly() {
    retention.runHourlyCleanup();
  }
}
