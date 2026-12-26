package com.schippernaasttilde.collab.messaging.adapter.in.ws;

import com.schippernaasttilde.collab.messaging.adapter.in.redis.AccessChanged;
import com.schippernaasttilde.collab.messaging.adapter.in.redis.LiveFanOut;
import com.schippernaasttilde.collab.messaging.adapter.in.ws.AccessTokens.Caller;
import com.schippernaasttilde.collab.messaging.application.port.in.CheckChannelAccess;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.LockSupport;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

/** The connections of this instance: who they belong to, until when, and what they listen to. */
@Component
@Profile("app")
class LiveSessions {

  private static final Logger LOG = LoggerFactory.getLogger(LiveSessions.class);

  /** How long a client may take to send a new token. */
  private static final Duration GRACE = Duration.ofSeconds(60);

  private static final CloseStatus RESTART = new CloseStatus(1012, "SERVICE_RESTART");

  /**
   * How many connections to end per second when this instance stops, and how long that may take.
   * All at once, they would also come back at once, and nobody could chat for many seconds.
   */
  private static final int LEAVING = 100;

  private static final Duration LEAVE = Duration.ofSeconds(12);

  private static final class Session {
    private final String id;
    private final WebSocketSession socket;
    private final Instant openedAt;
    private final Map<String, Destination> subscriptions = new ConcurrentHashMap<>();
    private volatile Caller caller;
    private boolean counted; // guarded by this

    private Session(WebSocketSession socket, Instant openedAt) {
      this.id = socket.getId();
      this.socket = socket;
      this.openedAt = openedAt;
    }
  }

  private final Map<String, Session> sessions = new ConcurrentHashMap<>();
  private volatile boolean stopping;
  private final LiveFanOut fanOut;
  private final CheckChannelAccess access;
  private final MessageChannel fromClients;
  private final MessageChannel toClients;
  private final int maxPerUser;
  private final Clock clock;

  LiveSessions(
      LiveFanOut fanOut,
      CheckChannelAccess access,
      @Lazy @Qualifier("clientInboundChannel") MessageChannel fromClients,
      @Lazy @Qualifier("clientOutboundChannel") MessageChannel toClients,
      @Value("${collab.messaging.web-socket.max-sessions-per-user}") int maxPerUser,
      Clock clock,
      MeterRegistry meters) {
    this.fanOut = fanOut;
    this.access = access;
    this.fromClients = fromClients;
    this.toClients = toClients;
    this.maxPerUser = maxPerUser;
    this.clock = clock;
    Gauge.builder("chat.ws.sessions", sessions, Map::size)
        .description("Open chat connections on this instance")
        .register(meters);
  }

  void opened(WebSocketSession socket) {
    var session = new Session(socket, clock.instant());
    sessions.put(session.id, session);
    if (stopping) {
      close(session, RESTART);
    }
  }

  void closed(String sessionId) {
    var session = sessions.remove(sessionId);
    if (session != null) {
      session.subscriptions.keySet().forEach(it -> forget(session, it));
      synchronized (session) {
        if (session.counted) {
          fanOut.userDisconnected(session.caller.userId());
        }
      }
    }
  }

  void authenticated(String sessionId, Caller caller) {
    var session = sessions.get(sessionId);
    if (session == null || session.caller != null) {
      throw new StompRefusal("INVALID_REQUEST");
    }
    synchronized (session) {
      if (sessions.get(sessionId) != session) {
        return; // closed already
      }
      fanOut.userConnected(caller.userId());
      session.counted = true;
      session.caller = caller;
    }
    closeOldest(caller.userId());
  }

  private void closeOldest(UUID userId) {
    var own =
        ofUser(userId).stream().sorted(Comparator.comparing((Session it) -> it.openedAt)).toList();
    for (var it : own.subList(0, Math.max(0, own.size() - maxPerUser))) {
      close(it, CloseStatus.POLICY_VIOLATION.withReason("TOO_MANY_SESSIONS"));
    }
  }

  /** Ignores a token of someone else: the connection then ends with its old token. */
  void renew(String sessionId, Caller caller) {
    var session = sessions.get(sessionId);
    if (session != null
        && session.caller != null
        && session.caller.userId().equals(caller.userId())) {
      session.caller = caller;
    }
  }

  Optional<Caller> caller(String sessionId) {
    return Optional.ofNullable(sessions.get(sessionId)).map(it -> it.caller);
  }

  void subscribe(String sessionId, String subscriptionId, Destination destination) {
    var session = sessions.get(sessionId);
    if (session == null || session.caller == null) {
      throw new StompRefusal("UNAUTHENTICATED");
    }
    if (!mayListen(session.caller.userId(), destination)) {
      throw new StompRefusal("NOT_FOUND");
    }
    if (session.subscriptions.putIfAbsent(subscriptionId, destination) != null) {
      throw new StompRefusal("INVALID_REQUEST");
    }
    switch (destination) {
      case Destination.Channel(var id) -> fanOut.watchChannel(id);
      case Destination.Presence(var id) -> fanOut.watchPresence(id);
      case Destination.Own() -> {}
    }
    if (sessions.get(sessionId) != session) {
      forget(session, subscriptionId); // closed in the meantime
    } else if (!mayListen(session.caller.userId(), destination)) {
      end(session, subscriptionId); // lost access in the meantime
    }
  }

  private boolean mayListen(UUID userId, Destination destination) {
    return switch (destination) {
      case Destination.Channel(var id) -> access.canRead(userId, id);
      case Destination.Presence(var id) -> access.isInWorkspace(userId, id);
      case Destination.Own() -> true;
    };
  }

  void unsubscribe(String sessionId, String subscriptionId) {
    var session = sessions.get(sessionId);
    if (session != null && subscriptionId != null) {
      forget(session, subscriptionId);
    }
  }

  private void forget(Session session, String subscriptionId) {
    switch (session.subscriptions.remove(subscriptionId)) {
      case Destination.Channel(var id) -> fanOut.unwatchChannel(id);
      case Destination.Presence(var id) -> fanOut.unwatchPresence(id);
      case Destination.Own() -> {}
      case null -> {}
    }
  }

  /** Not on the thread that delivers events, because it asks the database. */
  @EventListener
  void on(AccessChanged change) {
    Thread.startVirtualThread(() -> {
      try {
        recheck(change.userId());
      } catch (RuntimeException e) {
        // Rather disconnect someone than let them listen on. The client connects again.
        LOG.warn("Could not check access again, so closed the connections", e);
        ofUser(change.userId()).forEach(it -> close(it, RESTART));
      }
    });
  }

  private void recheck(UUID userId) {
    for (var session : ofUser(userId)) {
      session.subscriptions.forEach((id, destination) -> {
        if (!mayListen(userId, destination)) {
          end(session, id);
          switch (destination) {
            case Destination.Channel(var channel) -> fanOut.tellRevoked(userId, channel, null);
            case Destination.Presence(var workspace) -> fanOut.tellRevoked(userId, null, workspace);
            case Destination.Own() -> {}
          }
        }
      });
    }
  }

  /** As if the client did it. {@link StompGate} sees the frame and calls {@link #unsubscribe}. */
  private void end(Session session, String subscriptionId) {
    var headers = StompHeaderAccessor.create(StompCommand.UNSUBSCRIBE);
    headers.setSessionId(session.id);
    headers.setSubscriptionId(subscriptionId);
    fromClients.send(MessageBuilder.createMessage(new byte[0], headers.getMessageHeaders()));
  }

  @Scheduled(fixedDelayString = "PT5S")
  void closeExpired() {
    var limit = clock.instant().minus(GRACE);
    for (var it : sessions.values()) {
      if (it.caller != null && it.caller.expiresAt().isBefore(limit)) {
        end(it.id, "TOKEN_EXPIRED");
      }
    }
  }

  /** Spring closes the connection after an ERROR frame. */
  void end(String sessionId, String code) {
    toClients.send(StompErrors.frame(code, sessionId));
  }

  /** Before Spring closes them itself, with a code that does not say to come back. */
  @EventListener
  void on(ContextClosedEvent event) {
    stopping = true;
    var leaving = List.copyOf(sessions.values());
    var pause = LEAVE.dividedBy(Math.max(leaving.size(), (int) (LEAVE.toSeconds() * LEAVING)));
    for (var it : leaving) {
      close(it, RESTART);
      LockSupport.parkNanos(pause.toNanos());
    }
  }

  private List<Session> ofUser(UUID userId) {
    return sessions.values().stream()
        .filter(it -> it.caller != null && it.caller.userId().equals(userId))
        .toList();
  }

  private static void close(Session session, CloseStatus status) {
    try {
      session.socket.close(status);
    } catch (java.io.IOException | RuntimeException e) {
      LOG.debug("Could not close a connection", e);
    }
  }
}
