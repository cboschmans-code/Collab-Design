package com.schippernaasttilde.collab.worker.application.port.in.push;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.time.Instant;
import java.util.UUID;

/** Sends pushes to the browsers of someone who is not looking at the app. */
@UseCase
public interface DeliverPush {

  /**
   * @param containerId the channel or document it is about
   */
  record RequestedPush(
      UUID notificationId,
      UUID userId,
      UUID containerId,
      boolean urgent,
      String title,
      String body,
      String link,
      Instant requestedAt) {}

  /** Can be repeated: a browser that got it does not get it again. */
  void deliver(RequestedPush push);
}
