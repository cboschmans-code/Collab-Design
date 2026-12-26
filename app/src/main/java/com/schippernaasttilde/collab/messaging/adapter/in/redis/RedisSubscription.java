package com.schippernaasttilde.collab.messaging.adapter.in.redis;

import io.lettuce.core.RedisChannelHandler;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisConnectionStateListener;
import io.lettuce.core.pubsub.RedisPubSubAdapter;
import io.lettuce.core.pubsub.StatefulRedisPubSubConnection;
import java.util.Collection;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * One connection for everything this instance listens to. Lettuce reconnects by itself and then
 * subscribes again. The first connection is made in the background: the app starts without Redis.
 */
@Component
@Profile("app")
class RedisSubscription implements DisposableBean {

  private static final Logger LOG = LoggerFactory.getLogger(RedisSubscription.class);
  private static final long CONFIRM_MS = 1_000;

  interface Listener {

    /** One at a time, in the order of arrival. */
    void onMessage(String channel, String message);

    /** Messages may have been missed. */
    void onReconnect();
  }

  private final LettuceConnectionFactory redis;
  private final Set<String> channels = ConcurrentHashMap.newKeySet();
  private final ExecutorService deliveries =
      Executors.newSingleThreadExecutor(
          Thread.ofPlatform().name("live-fan-out").daemon().factory());
  private volatile StatefulRedisPubSubConnection<String, String> connection;
  private volatile Listener listener;
  private boolean connectedBefore;

  RedisSubscription(LettuceConnectionFactory redis) {
    this.redis = redis;
  }

  void listen(Listener listener) {
    this.listener = listener;
  }

  int size() {
    return channels.size();
  }

  /** Waits a moment for Redis to confirm, so that what follows is not missed. */
  void subscribe(Collection<String> names) {
    channels.addAll(names);
    var current = connection;
    if (current != null && !names.isEmpty()) {
      try {
        current
            .async()
            .subscribe(names.toArray(String[]::new))
            .get(CONFIRM_MS, TimeUnit.MILLISECONDS);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
        LOG.warn("Redis did not confirm a subscription: {}", e.toString());
      }
    }
  }

  void unsubscribe(Collection<String> names) {
    channels.removeAll(names);
    var current = connection;
    if (current != null && !names.isEmpty()) {
      current.async().unsubscribe(names.toArray(String[]::new));
    }
  }

  /** Connects, and notices a connection that is dead without having been closed. */
  @Scheduled(fixedDelayString = "PT5S")
  void keepAlive() {
    var current = connection;
    try {
      if (current == null) {
        connect();
      } else if (current.isOpen()) {
        current.async().ping().get(2, TimeUnit.SECONDS);
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } catch (Exception e) {
      LOG.warn("Live events are paused: {}", e.toString());
      if (current != null) {
        connection = null;
        current.closeAsync();
      }
    }
  }

  private void connect() {
    var client = (RedisClient) redis.getRequiredNativeClient();
    var created = client.connectPubSub();
    created.addListener(
        new RedisPubSubAdapter<>() {
          @Override
          public void message(String channel, String message) {
            deliver(() -> listener.onMessage(channel, message));
          }
        });
    // Called for later connections only: this one is open already.
    created.addListener(
        new RedisConnectionStateListener() {
          @Override
          public void onRedisConnected(
              RedisChannelHandler<?, ?> handler, java.net.SocketAddress address) {
            deliver(listener::onReconnect);
          }
        });
    connection = created; // before reading the set, so that no new name falls in between
    if (!channels.isEmpty()) {
      created.sync().subscribe(channels.toArray(String[]::new));
    }
    if (connectedBefore) {
      deliver(listener::onReconnect);
    }
    connectedBefore = true;
  }

  private void deliver(Runnable delivery) {
    deliveries.execute(() -> {
      try {
        delivery.run();
      } catch (RuntimeException e) {
        LOG.error("Could not deliver a live event", e);
      }
    });
  }

  @Override
  public void destroy() {
    var current = connection;
    if (current != null) {
      current.close();
    }
    deliveries.shutdownNow();
  }
}
