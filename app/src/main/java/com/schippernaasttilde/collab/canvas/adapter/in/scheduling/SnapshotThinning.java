package com.schippernaasttilde.collab.canvas.adapter.in.scheduling;

import com.schippernaasttilde.collab.canvas.application.port.in.RetainCanvas;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Every hour, not with the daily retention: a busy document gets a snapshot every 30 seconds. */
@Component
@Profile("worker")
class SnapshotThinning {

  private static final Logger LOG = LoggerFactory.getLogger(SnapshotThinning.class);

  private final RetainCanvas retention;

  SnapshotThinning(RetainCanvas retention) {
    this.retention = retention;
  }

  @Scheduled(cron = "0 15 * * * *")
  @SchedulerLock(name = "canvas-snapshot-thinning", lockAtMostFor = "PT50M")
  void thin() {
    var deleted = retention.thinSnapshots();
    if (deleted > 0) {
      LOG.info("Deleted {} old snapshots", deleted);
    }
  }
}
