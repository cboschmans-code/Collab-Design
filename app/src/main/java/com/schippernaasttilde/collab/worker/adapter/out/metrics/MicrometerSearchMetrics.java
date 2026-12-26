package com.schippernaasttilde.collab.worker.adapter.out.metrics;

import com.schippernaasttilde.collab.worker.application.port.out.search.SearchMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.function.Supplier;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("app")
class MicrometerSearchMetrics implements SearchMetrics {

  private final Timer duration;

  MicrometerSearchMetrics(MeterRegistry meters) {
    duration =
        Timer.builder("search.query")
            .description("Searches by users, with the access check")
            .publishPercentileHistogram()
            .register(meters);
  }

  @Override
  public <T> T measure(Supplier<T> search) {
    return duration.record(search);
  }
}
