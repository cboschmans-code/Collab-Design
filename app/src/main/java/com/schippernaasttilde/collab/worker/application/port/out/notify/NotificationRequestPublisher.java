package com.schippernaasttilde.collab.worker.application.port.out.notify;

import com.schippernaasttilde.collab.worker.domain.model.notify.Notification;
import java.util.List;

/** Asks for pushes, and waits until the requests are safe. */
public interface NotificationRequestPublisher {

  /**
   * @param title of the push, which is not the title in the app
   */
  record PushRequest(Notification notification, String title) {}

  void publish(List<PushRequest> requests);
}
