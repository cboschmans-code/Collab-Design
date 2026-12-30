package com.schippernaasttilde.collab.worker.application.service.notify;

import com.schippernaasttilde.collab.worker.application.port.in.notify.RemoveBrowserUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.notify.RemoveBrowserUseCase.RemoveBrowser;
import com.schippernaasttilde.collab.worker.domain.repository.PushSubscriptionRepository;

public class RemoveBrowserHandler implements RemoveBrowserUseCase {

  private final PushSubscriptionRepository subscriptions;

  public RemoveBrowserHandler(PushSubscriptionRepository subscriptions) {
    this.subscriptions = subscriptions;
  }

  @Override
  public void handle(RemoveBrowser command) {
    subscriptions.delete(command.userId(), command.endpoint());
  }
}
