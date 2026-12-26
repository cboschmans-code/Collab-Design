package com.schippernaasttilde.collab.worker.adapter.out.metrics;

import com.schippernaasttilde.collab.worker.application.port.out.WorkerMetrics;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.List;
import java.util.function.Supplier;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("worker")
class MicrometerWorkerMetrics implements WorkerMetrics {

  /**
   * Counted from 0, because Prometheus does not see the first failure of a counter that is new.
   * Without a job in this list, its first failure after a start raises no alert.
   */
  private static final List<String> JOBS =
      List.of(
          "assets",
          "search",
          "notify",
          "push",
          "thumbnails",
          "exports",
          "retention-messages",
          "retention-files",
          "retention-documents",
          "retention-workspaces",
          "retention-workspace",
          "retention-notifications",
          "retention-uploads",
          "retention-processed-events",
          "retention-search-removals");

  /** Not "job": Prometheus uses that label itself, and drops metrics that have it too. */
  private static final String TASK = "task";

  private final MeterRegistry meters;

  MicrometerWorkerMetrics(MeterRegistry meters) {
    this.meters = meters;
    JOBS.forEach(this::failures);
  }

  @Override
  public <T> T measure(String job, Supplier<T> work) {
    try {
      return Timer.builder("worker.job.duration")
          .tag(TASK, job)
          .publishPercentileHistogram()
          .register(meters)
          .record(work);
    } catch (RuntimeException e) {
      failures(job).increment();
      throw e;
    }
  }

  private Counter failures(String job) {
    return meters.counter("worker.job.failures", TASK, job);
  }

  @Override
  public void infected() {
    meters.counter("worker.scan.infected").increment();
  }

  @Override
  public void purged(String kind, int count) {
    meters.counter("worker.retention.purged", "kind", kind).increment(count);
  }
}
