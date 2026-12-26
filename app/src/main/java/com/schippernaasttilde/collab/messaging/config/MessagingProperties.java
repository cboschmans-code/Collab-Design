package com.schippernaasttilde.collab.messaging.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** See "Configuration" in the Messaging module doc. */
@ConfigurationProperties("collab.messaging")
public record MessagingProperties(
    int maxTextLength,
    Duration editWindow,
    int maxDmMembers,
    int sendsPerSecond,
    int reactionsPerMinute,
    int broadcastMentionMinMembers,
    WebSocket webSocket) {

  /**
   * @param allowedOrigin the web app; other sites cannot open a socket
   */
  public record WebSocket(String allowedOrigin, int heartbeatMs, int maxSessionsPerUser) {}
}
