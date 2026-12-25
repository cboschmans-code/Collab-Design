package com.schippernaasttilde.collab.assets.config;

import java.net.URI;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** See "Configuration" in the Assets module doc. */
@ConfigurationProperties("collab.assets")
public record AssetsProperties(
    String bucketUploads,
    String bucketThumbnails,
    long maxSizeBytes,
    Duration uploadUrlTtl,
    Duration downloadUrlTtl,
    Duration thumbnailUrlTtl,
    Duration scanTimeout,
    long workspaceQuotaBytes,
    int uploadsPerMinute,
    S3 s3) {

  /**
   * @param publicEndpoint where browsers reach storage; can differ from the endpoint we use
   */
  public record S3(
      URI endpoint, URI publicEndpoint, String region, String accessKey, String secretKey) {}
}
