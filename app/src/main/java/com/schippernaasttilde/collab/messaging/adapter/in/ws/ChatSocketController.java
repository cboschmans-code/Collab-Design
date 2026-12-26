package com.schippernaasttilde.collab.messaging.adapter.in.ws;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.schippernaasttilde.collab.messaging.adapter.in.web.MessagingProblems;
import com.schippernaasttilde.collab.messaging.adapter.in.web.SendMetrics;
import com.schippernaasttilde.collab.messaging.application.port.in.PostMessages;
import com.schippernaasttilde.collab.messaging.application.port.in.PostMessages.SendMessage;
import com.schippernaasttilde.collab.messaging.application.port.in.TrackPresence;
import com.schippernaasttilde.collab.messaging.application.view.PresenceView;
import com.schippernaasttilde.collab.shared.ratelimit.RateLimits;
import java.security.Principal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.TransientDataAccessException;
import org.springframework.messaging.converter.MessageConversionException;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.stereotype.Controller;
import org.springframework.web.ErrorResponseException;

/** What clients send. Every message gets an ack; the rest is not answered. */
@Controller
@Profile("app")
class ChatSocketController {

  private static final Logger LOG = LoggerFactory.getLogger(ChatSocketController.class);
  private static final int MAX_ASSETS = 20;

  record NewMessage(UUID clientId, String text, UUID threadRootId, List<UUID> assetIds) {}

  @JsonInclude(JsonInclude.Include.NON_NULL)
  record Ack(UUID clientId, UUID messageId, Instant createdAt, String error) {

    static Ack failed(UUID clientId, String error) {
      return new Ack(clientId, null, null, error);
    }
  }

  record NewStatus(String status) {}

  record NewToken(String token) {}

  private final PostMessages messages;
  private final TrackPresence presence;
  private final LiveSessions sessions;
  private final AccessTokens tokens;
  private final RateLimits rateLimits;
  private final SendMetrics metrics;
  private final int sendsPerSecond;

  ChatSocketController(
      PostMessages messages,
      TrackPresence presence,
      LiveSessions sessions,
      AccessTokens tokens,
      RateLimits rateLimits,
      SendMetrics metrics,
      @Value("${collab.messaging.sends-per-second}") int sendsPerSecond) {
    this.messages = messages;
    this.presence = presence;
    this.sessions = sessions;
    this.tokens = tokens;
    this.rateLimits = rateLimits;
    this.metrics = metrics;
    this.sendsPerSecond = sendsPerSecond;
  }

  @MessageMapping("/channels/{id}/messages")
  @SendToUser(destinations = "/queue/acks", broadcast = false)
  Ack send(@DestinationVariable UUID id, @Payload NewMessage message, Principal user) {
    return metrics.measure(() -> post(id, message, UUID.fromString(user.getName())), Ack::error);
  }

  private Ack post(UUID channelId, NewMessage message, UUID userId) {
    var clientId = message.clientId();
    var assets = message.assetIds() == null ? List.<UUID>of() : message.assetIds();
    if (clientId == null
        || assets.size() > MAX_ASSETS
        || assets.stream().anyMatch(Objects::isNull)) {
      return Ack.failed(clientId, "INVALID_REQUEST");
    }
    try {
      rateLimits.check("message-sends", userId, sendsPerSecond, Duration.ofSeconds(1));
      return messages
          .send(
              new SendMessage(
                  userId, channelId, clientId, message.text(), message.threadRootId(), assets))
          .fold(
              error -> Ack.failed(clientId, MessagingProblems.code(error)),
              it -> new Ack(clientId, it.id(), it.createdAt(), null));
    } catch (ErrorResponseException e) {
      return Ack.failed(clientId, String.valueOf(e.getBody().getProperties().get("code")));
    } catch (TransientDataAccessException
        | org.springframework.dao.DataAccessResourceFailureException
        | org.springframework.transaction.CannotCreateTransactionException e) {
      LOG.warn("Could not save a message: {}", e.toString());
      return Ack.failed(clientId, "UNAVAILABLE");
    } catch (RuntimeException e) {
      LOG.error("Could not save a message", e);
      return Ack.failed(clientId, "INTERNAL_SERVER_ERROR");
    }
  }

  @MessageMapping("/channels/{id}/typing")
  void typing(@DestinationVariable UUID id, Principal user) {
    var userId = UUID.fromString(user.getName());
    try {
      rateLimits.check("typing:" + id, userId, 1, Duration.ofSeconds(3));
    } catch (ErrorResponseException e) {
      return; // others see it already
    }
    presence.typing(userId, id);
  }

  @MessageMapping("/presence")
  void presence(
      @Payload NewStatus status, @Header("simpSessionId") String sessionId, Principal user) {
    var workspaces = sessions.caller(sessionId).map(AccessTokens.Caller::workspaces);
    if (workspaces.isPresent() && status.status() != null) {
      switch (status.status()) {
        case "online" -> heartbeat(user, workspaces.get(), PresenceView.Status.ONLINE);
        case "away" -> heartbeat(user, workspaces.get(), PresenceView.Status.AWAY);
        default -> LOG.debug("Unknown presence status");
      }
    }
  }

  private void heartbeat(Principal user, Set<UUID> workspaces, PresenceView.Status status) {
    presence.heartbeat(UUID.fromString(user.getName()), workspaces, status);
  }

  /** A bad token changes nothing: the connection then ends with its old one. */
  @MessageMapping("/auth")
  void renew(@Payload NewToken token, @Header("simpSessionId") String sessionId) {
    try {
      sessions.renew(sessionId, tokens.read(token.token() == null ? "" : token.token()));
    } catch (StompRefusal e) {
      LOG.debug("Refused a new token: {}", e.code());
    }
  }

  /** The body is not what we expect, so there is no client id to answer with. */
  @MessageExceptionHandler
  @SendToUser(destinations = "/queue/acks", broadcast = false)
  Ack invalid(MessageConversionException e) {
    return Ack.failed(null, "INVALID_REQUEST");
  }

  @MessageExceptionHandler
  void failed(Exception e) {
    LOG.warn("Could not handle a frame", e);
  }
}
