package com.schippernaasttilde.collab.shared.metrics;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.source.ConfigurationPropertyCaching;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Spring Modulith looks up the name of the application at every call between modules, for its
 * traces. Spring Boot reads all system properties again for that, behind one lock. Ours never
 * change once the app runs.
 */
@Component
class CachedProperties {

  @EventListener
  void remember(ApplicationReadyEvent ready) {
    ConfigurationPropertyCaching.get(ready.getApplicationContext().getEnvironment()).enable();
  }
}
