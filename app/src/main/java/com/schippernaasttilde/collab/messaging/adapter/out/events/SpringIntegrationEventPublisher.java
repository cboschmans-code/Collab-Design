package com.schippernaasttilde.collab.messaging.adapter.out.events;

import com.schippernaasttilde.collab.messaging.application.port.out.IntegrationEventPublisher;
import com.schippernaasttilde.collab.shared.domain.IntegrationEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component("messagingIntegrationEventPublisher")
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
