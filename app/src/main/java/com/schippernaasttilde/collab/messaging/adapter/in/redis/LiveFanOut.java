package com.schippernaasttilde.collab.messaging.adapter.in.redis;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.schippernaasttilde.collab.messaging.application.port.in.CheckChannelAccess;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Profile;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.simp.user.SimpUserRegistry;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.util.MimeTypeUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Brings events from Redis to the clients on this instance. Listens to the channels of connected
 * users, and to what clients have subscribed to.
 */
@Component
@Profile("app")
public class LiveFanOut implements RedisSubscription.Listener {

  private static final Logger LOG = LoggerFactory.getLogger(LiveFanOut.class);
  private static final String CHANNEL = "collab:chat:channel:";
  private static final String USER = "collab:chat:user:";
  private static final String PRESENCE = "collab:presence:events:";
  private static final String ACCESS_CHANGED = "collab:auth:access-changed";

  private record Envelope(String type, UUID id, Instant ts, Object data) {}

  @JsonInclude(JsonInclude.Include.NON_NULL)
  private record Activity(
      UUID channelId,
      UUID messageId,
      UUID threadRootId,
      UUID authorId,
      boolean mentionsYou,
      boolean mentionsEveryone) {}

  private record PresenceChange(String userId, String status) {}

  private record PresenceChanges(List<PresenceChange> changes) {}

  private static final class LocalUser {
    private int sessions;
    private final Set<UUID> channels = new LinkedHashSet<>();
  }

  private final RedisSubscription subscription;
  private final CheckChannelAccess access;
  private final ObjectProvider<SimpMessagingTemplate> clients;
  private final ObjectProvider<SimpUserRegistry> registry;
  private final ApplicationEventPublisher events;
  private final JsonMapper json;
  private final IdGenerator ids;
  private final Clock clock;
  private final Timer latency;

  /** How many users and subscriptions need a Redis channel. Guarded by this. */
  private final Map<String, Integer> needed = new HashMap<>();

  private final Map<UUID, LocalUser> users = new HashMap<>(); // guarded by this

  /** The latest status of each user, for each workspace. Guarded by itself. */
  private final Map<String, Map<String, String>> presence = new HashMap<>();

  LiveFanOut(
      RedisSubscription subscription,
      CheckChannelAccess access,
      ObjectProvider<SimpMessagingTemplate> clients,
      ObjectProvider<SimpUserRegistry> registry,
      ApplicationEventPublisher events,
      JsonMapper json,
      IdGenerator ids,
      Clock clock,
      MeterRegistry meters) {
    this.subscription = subscription;
    this.access = access;
    this.clients = clients;
    this.registry = registry;
    this.events = events;
    this.json = json;
    this.ids = ids;
    this.clock = clock;
    latency =
        Timer.builder("chat.fanout.latency")
            .description("From the change to its delivery on this instance")
            .publishPercentileHistogram()
            .register(meters);
    Gauge.builder("chat.redis.subscriptions", subscription, RedisSubscription::size)
        .description("Redis channels this instance listens to")
        .register(meters);
    subscription.listen(this);
    subscription.subscribe(List.of(ACCESS_CHANGED));
  }

  /** Listens for the user before loading their channels, so that no change falls in between. */
  public void userConnected(UUID userId) {
    if (addSession(userId)) {
      need(List.of(USER + userId));
      try {
        join(userId, access.joinedChannelIds(userId));
      } catch (RuntimeException e) {
        userDisconnected(userId);
        throw e;
      }
    }
  }

  private synchronized boolean addSession(UUID userId) {
    var user = users.computeIfAbsent(userId, it -> new LocalUser());
    user.sessions++;
    return user.sessions == 1;
  }

  public void userDisconnected(UUID userId) {
    var names = new ArrayList<String>();
    synchronized (this) {
      var user = users.get(userId);
      if (user == null || --user.sessions > 0) {
        return;
      }
      users.remove(userId);
      names.add(USER + userId);
      user.channels.forEach(it -> names.add(CHANNEL + it));
    }
    release(names);
  }

  public void watchChannel(UUID channelId) {
    need(List.of(CHANNEL + channelId));
  }

  public void unwatchChannel(UUID channelId) {
    release(List.of(CHANNEL + channelId));
  }

  public void watchPresence(UUID workspaceId) {
    need(List.of(PRESENCE + workspaceId));
  }

  public void unwatchPresence(UUID workspaceId) {
    release(List.of(PRESENCE + workspaceId));
  }

  private void join(UUID userId, Collection<UUID> channelIds) {
    var names = new ArrayList<String>();
    synchronized (this) {
      var user = users.get(userId);
      if (user == null) {
        return;
      }
      for (var it : channelIds) {
        if (user.channels.add(it)) {
          names.add(CHANNEL + it);
        }
      }
    }
    need(names);
  }

  private void leave(UUID userId, UUID channelId) {
    synchronized (this) {
      var user = users.get(userId);
      if (user == null || !user.channels.remove(channelId)) {
        return;
      }
    }
    release(List.of(CHANNEL + channelId));
  }

  private void need(Collection<String> names) {
    var added = new ArrayList<String>();
    synchronized (this) {
      for (var it : names) {
        if (needed.merge(it, 1, Integer::sum) == 1) {
          added.add(it);
        }
      }
    }
    subscription.subscribe(added);
  }

  /** Under the lock, so that it cannot undo a subscription that someone just asked for. */
  private synchronized void release(Collection<String> names) {
    var unused = new ArrayList<String>();
    for (var it : names) {
      if (needed.computeIfPresent(it, (name, count) -> count == 1 ? null : count - 1) == null) {
        unused.add(it);
      }
    }
    subscription.unsubscribe(unused);
  }

  @Override
  public void onMessage(String channel, String message) {
    if (channel.startsWith(CHANNEL)) {
      var id = UUID.fromString(channel.substring(CHANNEL.length()));
      var envelope = json.readTree(message);
      send("/topic/channels/" + id, message);
      if (envelope.path("type").asString().equals("message.created")) {
        sendActivity(id, envelope.path("data"));
      }
      measure(envelope);
    } else if (channel.startsWith(USER)) {
      var id = UUID.fromString(channel.substring(USER.length()));
      var envelope = json.readTree(message);
      sendToUser(id, message);
      followMembership(id, envelope);
      measure(envelope);
    } else if (channel.startsWith(PRESENCE)) {
      var data = json.readTree(message).path("data");
      synchronized (presence) {
        presence
            .computeIfAbsent(channel.substring(PRESENCE.length()), it -> new LinkedHashMap<>())
            .put(data.path("userId").asString(), data.path("status").asString());
      }
    } else if (channel.equals(ACCESS_CHANGED)) {
      var change = json.readTree(message);
      if (!change.path("userId").isString()) {
        return; // a deleted workspace: each member hears of that with workspace.deleted
      }
      var userId = uuid(change, "userId");
      access.forget(userId, uuid(change, "workspaceId"));
      events.publishEvent(new AccessChanged(userId));
    } else {
      LOG.warn("Nobody handles {}", channel);
    }
  }

  /**
   * All changes of a second in one event. When a thousand colleagues come back at once, for example
   * after a restart, one event for each of them to all others would be a million.
   */
  @Scheduled(fixedDelay = 1, timeUnit = TimeUnit.SECONDS)
  void sendPresence() {
    Map<String, Map<String, String>> collected;
    synchronized (presence) {
      collected = Map.copyOf(presence);
      presence.clear();
    }
    collected.forEach((workspace, statuses) -> {
      var changes =
          statuses.entrySet().stream()
              .map(it -> new PresenceChange(it.getKey(), it.getValue()))
              .toList();
      send(
          "/topic/workspaces/" + workspace + "/presence",
          envelope("presence.changed", new PresenceChanges(changes)));
    });
  }

  /** Every client on this instance may have missed events, and has to fetch them. */
  @Override
  public void onReconnect() {
    List<UUID> connected;
    synchronized (this) {
      connected = List.copyOf(users.keySet());
    }
    for (var user : connected) {
      join(user, access.joinedChannelIds(user));
      events.publishEvent(new AccessChanged(user));
      sendToUser(user, envelope("resync", Map.of()));
    }
  }

  private void followMembership(UUID userId, JsonNode envelope) {
    var data = envelope.path("data");
    switch (envelope.path("type").asString()) {
      case "channel.member-joined" -> join(userId, List.of(uuid(data, "channelId")));
      case "channel.member-left" -> {
        leave(userId, uuid(data, "channelId"));
        events.publishEvent(new AccessChanged(userId));
      }
      case "workspace.restored" -> join(userId, access.joinedChannelIds(userId));
      case "access.revoked", "workspace.deleted" -> {
        // Its channels are gone by now, when it is about a workspace.
        var joined = access.joinedChannelIds(userId);
        for (var it : channelsOf(userId)) {
          if (!joined.contains(it)) {
            leave(userId, it);
          }
        }
        events.publishEvent(new AccessChanged(userId));
      }
      default -> {
        // The client knows what to do.
      }
    }
  }

  private synchronized List<UUID> channelsOf(UUID userId) {
    var user = users.get(userId);
    return user == null ? List.of() : List.copyOf(user.channels);
  }

  private void sendActivity(UUID channelId, JsonNode message) {
    var author = uuid(message, "authorId");
    var root = message.path("threadRootId");
    var everyone = message.path("mentionsEveryone").asBoolean();
    var mentioned = new LinkedHashSet<String>();
    message.path("mentions").forEach(it -> mentioned.add(it.asString()));
    List<UUID> members;
    synchronized (this) {
      members =
          users.entrySet().stream()
              .filter(it -> it.getValue().channels.contains(channelId))
              .map(Map.Entry::getKey)
              .filter(it -> !it.equals(author))
              .toList();
    }
    if (members.isEmpty()) {
      return;
    }
    // Written once for all, because a channel can have hundreds of members.
    var messageId = uuid(message, "id");
    var rootId = root.isString() ? UUID.fromString(root.asString()) : null;
    var forMentioned =
        envelope(
            "channel.activity", new Activity(channelId, messageId, rootId, author, true, everyone));
    var forOthers =
        envelope(
            "channel.activity",
            new Activity(channelId, messageId, rootId, author, false, everyone));
    for (var user : members) {
      sendToUser(user, mentioned.contains(user.toString()) ? forMentioned : forOthers);
    }
  }

  /** For one user on this instance only, such as when their subscription ends. */
  public void tellRevoked(UUID userId, UUID channelId, UUID workspaceId) {
    var data = new HashMap<String, UUID>();
    data.put("channelId", channelId);
    data.put("workspaceId", workspaceId);
    sendToUser(userId, envelope("access.revoked", data));
  }

  private String envelope(String type, Object data) {
    return json.writeValueAsString(new Envelope(type, ids.next(), clock.instant(), data));
  }

  /**
   * One message for each connection. Given one for all of them, Spring sends it to the first and
   * fails on the others, because we have it keep the messages of a client in order.
   */
  private void sendToUser(UUID userId, String message) {
    var user = registry.getObject().getUser(userId.toString());
    if (user != null) {
      for (var session : user.getSessions()) {
        send("/user/" + userId + "/queue/events", message, session.getId());
      }
    }
  }

  private void send(String destination, String message) {
    send(destination, message, null);
  }

  private void send(String destination, String message, String sessionId) {
    var headers = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
    headers.setContentType(MimeTypeUtils.APPLICATION_JSON);
    headers.setSessionId(sessionId);
    headers.setLeaveMutable(true);
    clients
        .getObject()
        .send(
            destination,
            MessageBuilder.createMessage(
                message.getBytes(StandardCharsets.UTF_8), headers.getMessageHeaders()));
  }

  private void measure(JsonNode envelope) {
    var sent = Instant.parse(envelope.path("ts").asString());
    var taken = Duration.between(sent, clock.instant());
    latency.record(taken.isNegative() ? Duration.ZERO : taken); // clocks differ a little
  }

  private static UUID uuid(JsonNode node, String field) {
    return UUID.fromString(node.path(field).asString());
  }
}
