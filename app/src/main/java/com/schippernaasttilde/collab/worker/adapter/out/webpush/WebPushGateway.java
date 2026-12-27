package com.schippernaasttilde.collab.worker.adapter.out.webpush;

import com.nimbusds.jose.JOSEException;
import com.schippernaasttilde.collab.worker.application.port.out.push.PushGateway;
import com.schippernaasttilde.collab.worker.application.port.out.push.PushSubscriptionRecord;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
@Profile("worker")
class WebPushGateway implements PushGateway {

  private static final Logger LOG = LoggerFactory.getLogger(WebPushGateway.class);
  private static final Duration CONNECT = Duration.ofSeconds(5);
  private static final Duration ANSWER = Duration.ofSeconds(10);
  private static final long KEEP_SECONDS = Duration.ofHours(1).toSeconds();

  private record Payload(String title, String body, String link, UUID notificationId) {}

  private final VapidTokens tokens;
  private final JsonMapper json;

  /** Never follows a redirect: only the endpoint itself has been checked. */
  private final HttpClient http =
      HttpClient.newBuilder()
          .connectTimeout(CONNECT)
          .followRedirects(HttpClient.Redirect.NEVER)
          .build();

  WebPushGateway(VapidTokens tokens, JsonMapper json) {
    this.tokens = tokens;
    this.json = json;
  }

  @Override
  public Result send(PushSubscriptionRecord to, Push push) {
    var payload =
        json.writeValueAsBytes(
            new Payload(push.title(), push.body(), push.link(), push.notificationId()));
    byte[] encrypted;
    try {
      encrypted =
          PushEncryption.encrypt(
              payload,
              Base64.getUrlDecoder().decode(to.p256dh()),
              Base64.getUrlDecoder().decode(to.auth()));
    } catch (GeneralSecurityException | IllegalArgumentException e) {
      LOG.warn("Subscription {} has unusable keys: {}", to.id(), e.toString());
      return Result.GONE;
    }
    try {
      var endpoint = URI.create(to.endpoint());
      var request =
          HttpRequest.newBuilder(endpoint)
              .timeout(ANSWER)
              .header("Authorization", tokens.authorization(endpoint))
              .header("Content-Encoding", "aes128gcm")
              .header("Content-Type", "application/octet-stream")
              .header("TTL", String.valueOf(KEEP_SECONDS))
              .header("Urgency", push.urgent() ? "high" : "normal")
              .POST(HttpRequest.BodyPublishers.ofByteArray(encrypted))
              .build();
      return result(
          endpoint, http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode());
    } catch (IOException e) {
      LOG.warn("No answer from a push service: {}", e.toString());
      return Result.UNAVAILABLE;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return Result.UNAVAILABLE;
    } catch (JOSEException e) {
      throw new IllegalStateException("Could not sign", e);
    }
  }

  private static Result result(URI endpoint, int status) {
    if (status >= 200 && status < 300) {
      return Result.DELIVERED;
    }
    if (status == 404 || status == 410) {
      return Result.GONE;
    }
    LOG.warn("{} answered {}", endpoint.getHost(), status);
    return status == 429 || status >= 500 ? Result.UNAVAILABLE : Result.REFUSED;
  }
}
