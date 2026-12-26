package com.schippernaasttilde.collab.canvas.adapter.out.metrics;

import com.schippernaasttilde.collab.canvas.application.port.out.CanvasMetrics;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("app")
class MicrometerCanvasMetrics implements CanvasMetrics {

  private final MeterRegistry meters;
  private final DistributionSummary sizes;

  MicrometerCanvasMetrics(MeterRegistry meters) {
    this.meters = meters;
    this.sizes =
        DistributionSummary.builder("canvas.snapshot")
            .baseUnit("bytes")
            .publishPercentileHistogram()
            .register(meters);
  }

  @Override
  public void snapshotStored(long bytes, Duration took) {
    meters.counter("canvas.snapshots.stored").increment();
    meters.timer("canvas.snapshot.store").record(took);
    sizes.record(bytes);
  }

  @Override
  public void snapshotConflict() {
    meters.counter("canvas.snapshot.conflicts").increment();
  }

  @Override
  public void projectionInvalid() {
    meters.counter("canvas.projection.invalid").increment();
  }

  @Override
  public void accessChecked(String result) {
    meters.counter("canvas.access.checks", "result", result).increment();
  }
}
