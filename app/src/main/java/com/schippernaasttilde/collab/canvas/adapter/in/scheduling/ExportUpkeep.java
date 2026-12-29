package com.schippernaasttilde.collab.canvas.adapter.in.scheduling;

import com.schippernaasttilde.collab.canvas.application.port.in.CleanUpExports;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("app")
class ExportUpkeep {

  private final CleanUpExports exports;

  ExportUpkeep(CleanUpExports exports) {
    this.exports = exports;
  }

  @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
  @SchedulerLock(name = "canvas-stuck-exports")
  void failStuck() {
    exports.failStuck();
  }

  @Scheduled(cron = "0 45 * * * *")
  @SchedulerLock(name = "canvas-expired-exports")
  void deleteExpired() {
    exports.deleteExpired();
  }
}
