package com.schippernaasttilde.collab.canvas.application.port.out;

import com.schippernaasttilde.collab.shared.domain.IntegrationEvent;

public interface IntegrationEventPublisher {
  void publish(IntegrationEvent event);
}
