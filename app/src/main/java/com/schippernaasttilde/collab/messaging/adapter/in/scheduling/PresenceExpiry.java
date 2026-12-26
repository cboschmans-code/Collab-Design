package com.schippernaasttilde.collab.messaging.adapter.in.scheduling;

import com.schippernaasttilde.collab.messaging.application.port.in.TrackPresence;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("app")
class PresenceExpiry {

  private final TrackPresence presence;

  PresenceExpiry(TrackPresence presence) {
    this.presence = presence;
  }

  @Scheduled(fixedDelayString = "PT30S", initialDelayString = "PT30S")
  @SchedulerLock(name = "messaging-presence-expiry", lockAtMostFor = "PT1M")
  void expire() {
    presence.expireStale();
  }
}
