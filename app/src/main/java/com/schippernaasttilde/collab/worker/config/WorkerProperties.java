package com.schippernaasttilde.collab.worker.config;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** See "Configuration" in the Worker module doc. */
@ConfigurationProperties("collab.worker")
public record WorkerProperties(
    Path tmpDir, Clamd clamd, URI canvasRenderUrl, Storage storage, Retention retention) {

  public record Clamd(String host, int port, Duration timeout) {}

  public record Storage(
      String bucketUploads,
      String bucketThumbnails,
      String bucketExports,
      URI endpoint,
      String region,
      String accessKey,
      String secretKey) {}

  public record Retention(int softDeleteDays, int notificationsKeepDays) {}
}
