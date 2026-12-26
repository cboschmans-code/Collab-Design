package com.schippernaasttilde.collab.canvas.config;

import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * See "Configuration" in the Canvas module doc.
 *
 * @param syncPublicUrl empty when canvas sync is on the same host as the web app
 */
@ConfigurationProperties("collab.canvas")
public record CanvasProperties(
    String publicUrl,
    String syncPublicUrl,
    long stateSoftLimitBytes,
    long stateHardLimitBytes,
    int projectionLimitBytes,
    int maxGrants,
    Set<Integer> supportedSchemaVersions,
    boolean collaborationByDefault) {

  /** Where browsers find canvas sync. */
  public String syncUrl() {
    return syncPublicUrl.isEmpty()
        ? publicUrl.replaceFirst("^http", "ws").replaceFirst("/$", "") + "/ws/canvas"
        : syncPublicUrl;
  }
}
