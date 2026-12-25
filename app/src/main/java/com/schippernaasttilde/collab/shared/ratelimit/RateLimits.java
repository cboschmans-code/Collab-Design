package com.schippernaasttilde.collab.shared.ratelimit;

import com.schippernaasttilde.collab.shared.web.Problems;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.redis.lettuce.Bucket4jLettuce;
import io.lettuce.core.RedisClient;
import io.lettuce.core.api.StatefulRedisConnection;
import io.lettuce.core.codec.ByteArrayCodec;
import io.lettuce.core.codec.RedisCodec;
import io.lettuce.core.codec.StringCodec;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.ErrorResponseException;

/**
 * Limits how often a user does something, over all instances together. Without Redis nothing is
 * limited: the app has to keep working then.
 */
@Component
@Profile("app")
public class RateLimits implements DisposableBean {

  private static final Logger LOG = LoggerFactory.getLogger(RateLimits.class);
  private static final Duration TIMEOUT = Duration.ofSeconds(1);

  private final LettuceConnectionFactory redis;
  private StatefulRedisConnection<String, byte[]> connection;
  private ProxyManager<String> buckets;

  RateLimits(LettuceConnectionFactory redis) {
    this.redis = redis;
  }

  /** Answers 429 when the user did this more than {@code limit} times in the period. */
  public void check(String name, UUID userId, int limit, Duration period) {
    ConsumptionProbe probe;
    try {
      var configuration =
          BucketConfiguration.builder()
              .addLimit(it -> it.capacity(limit).refillGreedy(limit, period))
              .build();
      probe =
          buckets()
              .getProxy("collab:ratelimit:" + name + ":" + userId, () -> configuration)
              .tryConsumeAndReturnRemaining(1);
    } catch (RuntimeException e) {
      LOG.warn("Not limiting {}: {}", name, e.toString());
      return;
    }
    if (!probe.isConsumed()) {
      var seconds = Duration.ofNanos(probe.getNanosToWaitForRefill()).toSeconds() + 1;
      var exception =
          new ErrorResponseException(
              HttpStatus.TOO_MANY_REQUESTS,
              Problems.of(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED"),
              null);
      exception.getHeaders().set(HttpHeaders.RETRY_AFTER, String.valueOf(seconds));
      throw exception;
    }
  }

  /** Connects on first use, because the app has to start without Redis. */
  private synchronized ProxyManager<String> buckets() {
    if (buckets == null) {
      var client = (RedisClient) redis.getRequiredNativeClient();
      connection = client.connect(RedisCodec.of(StringCodec.UTF8, ByteArrayCodec.INSTANCE));
      buckets =
          Bucket4jLettuce.casBasedBuilder(connection)
              .requestTimeout(TIMEOUT)
              .expirationAfterWrite(
                  ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(
                      Duration.ofSeconds(10)))
              .build();
    }
    return buckets;
  }

  @Override
  public synchronized void destroy() {
    if (connection != null) {
      connection.close();
    }
  }
}
