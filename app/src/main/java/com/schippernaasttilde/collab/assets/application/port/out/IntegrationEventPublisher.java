package com.schippernaasttilde.collab.assets.application.port.out;

import com.schippernaasttilde.collab.shared.domain.IntegrationEvent;

/** Tells other modules, and through Kafka the worker. Part of the current transaction. */
public interface IntegrationEventPublisher {
  void publish(IntegrationEvent event);
}
