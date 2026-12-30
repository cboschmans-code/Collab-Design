package com.schippernaasttilde.collab.assets.adapter.in.scheduling;

import com.schippernaasttilde.collab.assets.application.port.in.CleanUpScans;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("app")
class StuckScans {

  private final CleanUpScans scans;

  StuckScans(CleanUpScans scans) {
    this.scans = scans;
  }

  @Scheduled(fixedDelayString = "PT5M", initialDelayString = "PT1M")
  @SchedulerLock(name = "assets-stuck-scans")
  void fail() {
    scans.failStuckScans();
  }
}
