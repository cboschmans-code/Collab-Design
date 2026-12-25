package com.schippernaasttilde.collab.assets.adapter.out.metrics;

import com.schippernaasttilde.collab.assets.application.port.out.AssetMetrics;
import com.schippernaasttilde.collab.assets.domain.model.Status;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Profile("app")
class MicrometerAssetMetrics implements AssetMetrics {

  private final Map<String, Long> assetsByStatus = new ConcurrentHashMap<>();
  private final MeterRegistry meters;
  private final JdbcClient jdbc;

  MicrometerAssetMetrics(MeterRegistry meters, JdbcClient jdbc) {
    this.meters = meters;
    this.jdbc = jdbc;
    for (var status : Status.values()) {
      Gauge.builder("assets.status", () -> assetsByStatus.getOrDefault(status.name(), 0L))
          .description("Assets per status. Every instance reports the same: use max, not sum")
          .tag("status", status.name())
          .register(meters);
    }
  }

  @Override
  public void uploadCompleted(long sizeBytes) {
    meters.counter("assets.uploads", "result", "completed").increment();
    meters.counter("assets.upload.bytes").increment(sizeBytes);
  }

  @Override
  public void uploadRefused(String reason) {
    meters.counter("assets.uploads", "result", reason).increment();
  }

  @Override
  public void scanned(String result, Duration sinceUpload) {
    meters.timer("assets.scan.duration", "result", result).record(sinceUpload);
    if (result.equals("INFECTED")) {
      meters.counter("assets.quarantined").increment();
    }
  }

  @Scheduled(fixedDelayString = "PT60S")
  void count() {
    var counts = new HashMap<String, Long>();
    jdbc.sql("select status, count(*) as assets from assets.assets group by status")
        .query(row -> {
          counts.put(row.getString("status"), row.getLong("assets"));
        });
    assetsByStatus.keySet().retainAll(counts.keySet());
    assetsByStatus.putAll(counts);
  }
}
