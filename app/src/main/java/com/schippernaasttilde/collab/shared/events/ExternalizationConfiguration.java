package com.schippernaasttilde.collab.shared.events;

import java.util.List;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.modulith.events.EventExternalizationConfiguration;

@Configuration(proxyBeanMethods = false)
class ExternalizationConfiguration {

  ExternalizationConfiguration() {
    TrustedAvroClasses.register();
  }

  /** Spring Modulith's defaults, plus the mapping to Avro. */
  @Bean
  EventExternalizationConfiguration eventExternalization(List<AvroMapping<?>> mappings) {
    return EventExternalizationConfiguration.defaults("com.schippernaasttilde.collab")
        .mapping((Object event) -> toAvro(mappings, event))
        .build();
  }

  private static Object toAvro(List<AvroMapping<?>> mappings, Object event) {
    for (var mapping : mappings) {
      if (mapping.type().isInstance(event)) {
        return apply(mapping, event);
      }
    }
    return event;
  }

  private static <E> Object apply(AvroMapping<E> mapping, Object event) {
    return mapping.toAvro().apply(mapping.type().cast(event));
  }
}
