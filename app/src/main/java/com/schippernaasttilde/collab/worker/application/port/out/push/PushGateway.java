package com.schippernaasttilde.collab.worker.application.port.out.push;

import com.schippernaasttilde.collab.worker.domain.model.notify.PushSubscription;
import java.util.UUID;

public interface PushGateway {

  enum Result {
    DELIVERED,
    /** The browser has unsubscribed, or its keys are unusable. */
    GONE,
    /** Trying again may help. */
    UNAVAILABLE,
    /** Trying again gives the same answer. */
    REFUSED
  }

  record Push(UUID notificationId, String title, String body, String link, boolean urgent) {}

  Result send(PushSubscription to, Push push);
}
