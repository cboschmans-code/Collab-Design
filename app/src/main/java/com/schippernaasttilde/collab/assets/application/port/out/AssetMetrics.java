package com.schippernaasttilde.collab.assets.application.port.out;

import java.time.Duration;

public interface AssetMetrics {

  void uploadCompleted(long sizeBytes);

  /**
   * @param reason a fixed name, such as quota_exceeded
   */
  void uploadRefused(String reason);

  void scanned(String result, Duration sinceUpload);
}
