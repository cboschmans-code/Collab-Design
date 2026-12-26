package com.schippernaasttilde.collab.worker.adapter.out.metrics;

import com.schippernaasttilde.collab.worker.application.port.out.push.PushMetrics;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("worker")
class MicrometerPushMetrics implements PushMetrics {

  private final MeterRegistry meters;

  MicrometerPushMetrics(MeterRegistry meters) {
    this.meters = meters;
  }

  @Override
  public void result(String result) {
    meters.counter("worker.push.sent", "result", result).increment();
  }
}
