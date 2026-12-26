package com.schippernaasttilde.collab.worker.application.port.out.push;

import java.util.UUID;

/** Lets everything through when it cannot tell. */
public interface PushThrottle {

  /** False when another notification about this container came first, at most 30 s ago. */
  boolean claim(UUID userId, UUID containerId, UUID notificationId);

  boolean isDelivered(UUID notificationId, UUID subscriptionId);

  void delivered(UUID notificationId, UUID subscriptionId);
}
