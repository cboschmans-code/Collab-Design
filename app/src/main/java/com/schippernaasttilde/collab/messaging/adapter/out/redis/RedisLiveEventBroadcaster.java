package com.schippernaasttilde.collab.messaging.adapter.out.redis;

import com.schippernaasttilde.collab.messaging.application.port.out.LiveEventBroadcaster;
import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import com.schippernaasttilde.collab.messaging.application.view.LiveEvent;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * Publishes in the background, in the order of the commits: a Redis that does not answer must not
 * slow down who sends a message.
 */
@Component
@Profile("app")
class RedisLiveEventBroadcaster implements LiveEventBroadcaster, DisposableBean {

  private static final Logger LOG = LoggerFactory.getLogger(RedisLiveEventBroadcaster.class);
  private static final int MAX_WAITING = 10_000;

  /** By then clients have noticed, and have fetched what they missed. */
  private static final Duration TOO_LATE = Duration.ofSeconds(10);

  private record Envelope(String type, UUID id, Instant ts, Object data) {}

  private final StringRedisTemplate redis;
  private final JsonMapper json;
  private final IdGenerator ids;
  private final Clock clock;
  private final ThreadPoolExecutor publisher =
      new ThreadPoolExecutor(
          1,
          1,
          0,
          TimeUnit.SECONDS,
          new LinkedBlockingQueue<>(MAX_WAITING),
          Thread.ofPlatform().name("live-events").daemon().factory(),
          (task, executor) -> LOG.warn("Dropped a live event: too many are waiting"));

  RedisLiveEventBroadcaster(
      StringRedisTemplate redis, JsonMapper json, IdGenerator ids, Clock clock) {
    this.redis = redis;
    this.json = json;
    this.ids = ids;
    this.clock = clock;
  }

  @Override
  public void toChannel(UUID channelId, LiveEvent event) {
    publish("collab:chat:channel:" + channelId, event);
  }

  @Override
  public void toUser(UUID userId, LiveEvent event) {
    publish("collab:chat:user:" + userId, event);
  }

  @Override
  public void toWorkspace(UUID workspaceId, LiveEvent event) {
    publish("collab:presence:events:" + workspaceId, event);
  }

  private void publish(String channel, LiveEvent event) {
    AfterCommit.run(() -> {
      var envelope = new Envelope(type(event), ids.next(), clock.instant(), data(event));
      publisher.execute(() -> send(channel, envelope));
    });
  }

  private void send(String channel, Envelope envelope) {
    if (envelope.ts().plus(TOO_LATE).isBefore(clock.instant())) {
      return;
    }
    try {
      redis.convertAndSend(channel, json.writeValueAsString(envelope));
    } catch (RuntimeException e) {
      LOG.warn("Could not publish {}: {}", envelope.type(), e.toString());
    }
  }

  private static String type(LiveEvent event) {
    return switch (event) {
      case LiveEvent.MessageCreated it -> "message.created";
      case LiveEvent.MessageEdited it -> "message.edited";
      case LiveEvent.MessageDeleted it -> "message.deleted";
      case LiveEvent.ReactionChanged it -> "reaction.changed";
      case LiveEvent.ThreadUpdated it -> "thread.updated";
      case LiveEvent.Typing it -> "typing";
      case LiveEvent.ChannelUpdated it -> "channel.updated";
      case LiveEvent.MemberJoined it -> "channel.member-joined";
      case LiveEvent.MemberLeft it -> "channel.member-left";
      case LiveEvent.UnreadChanged it -> "unread.changed";
      case LiveEvent.MuteChanged it -> "channel.mute-changed";
      case LiveEvent.PresenceChanged it -> "presence.changed";
      case LiveEvent.WorkspaceDeleted it -> "workspace.deleted";
      case LiveEvent.WorkspaceRestored it -> "workspace.restored";
      case LiveEvent.AccessRevoked it -> "access.revoked";
    };
  }

  /** The records have the fields of the contract, except for these. */
  private static Object data(LiveEvent event) {
    return switch (event) {
      case LiveEvent.MessageCreated(var message) -> message;
      case LiveEvent.ChannelUpdated(var channel) -> channel(channel);
      case LiveEvent.PresenceChanged(var userId, var status) ->
          Map.of("userId", userId, "status", status.name().toLowerCase(Locale.ROOT));
      default -> event;
    };
  }

  private static com.schippernaasttilde.contracts.messaging.model.Channel channel(ChannelView it) {
    return new com.schippernaasttilde.contracts.messaging.model.Channel(
            it.id(),
            it.workspaceId(),
            it.dm()
                ? com.schippernaasttilde.contracts.messaging.model.ChannelKind.DM
                : com.schippernaasttilde.contracts.messaging.model.ChannelKind.CHANNEL,
            com.schippernaasttilde.contracts.messaging.model.ChannelVisibility.valueOf(
                it.visibility().name()),
            it.archived(),
            it.memberCount())
        .name(it.name())
        .topic(it.topic())
        .lastMessageAt(it.lastMessageAt())
        .dmUserIds(it.dmUserIds());
  }

  @Override
  public void destroy() throws InterruptedException {
    publisher.shutdown();
    publisher.awaitTermination(5, TimeUnit.SECONDS);
  }
}
