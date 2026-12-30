package com.schippernaasttilde.collab.worker.adapter.in.scheduling;

import com.schippernaasttilde.collab.worker.application.port.in.canvasrender.MakeNextThumbnail;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** On every worker, without a lock: the schedule gives each canvas to one of them. */
@Component
@Profile("worker")
class ThumbnailJobs {

  private static final int AT_ONCE = 100;

  private final MakeNextThumbnail thumbnails;

  ThumbnailJobs(MakeNextThumbnail thumbnails) {
    this.thumbnails = thumbnails;
  }

  /** On a thread of its own, or a slow one would hold up the other jobs. */
  @Scheduled(fixedDelay = 2_000, scheduler = "thumbnailScheduler")
  void makeThumbnails() {
    for (int i = 0; i < AT_ONCE && !Thread.currentThread().isInterrupted(); i++) {
      if (!thumbnails.makeNext()) {
        return;
      }
    }
  }
}
