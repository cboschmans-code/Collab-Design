package com.schippernaasttilde.collab.canvas.adapter.out.events;

import com.schippernaasttilde.collab.canvas.application.port.out.IntegrationEventPublisher;
import com.schippernaasttilde.collab.shared.domain.IntegrationEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component("canvasIntegrationEventPublisher")
class SpringIntegrationEventPublisher implements IntegrationEventPublisher {

  private final ApplicationEventPublisher events;

  SpringIntegrationEventPublisher(ApplicationEventPublisher events) {
    this.events = events;
  }

  @Override
  public void publish(IntegrationEvent event) {
    events.publishEvent(event);
  }
}
