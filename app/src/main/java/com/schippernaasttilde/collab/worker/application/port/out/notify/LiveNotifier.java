package com.schippernaasttilde.collab.worker.application.port.out.notify;

import com.schippernaasttilde.collab.worker.domain.model.notify.Notification;
import java.util.List;

/** Updates the bell in open clients. May fail without a trace: they fetch the list again. */
public interface LiveNotifier {

  void notified(List<Notification> notifications);
}
