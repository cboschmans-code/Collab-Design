package com.schippernaasttilde.collab.messaging.adapter.in.ws;

import java.security.Principal;
import java.util.regex.Pattern;
import org.springframework.context.annotation.Profile;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.stereotype.Component;

/** Sees every frame first. Lets in who has a token, and only to what they may see. */
@Component
@Profile("app")
class StompGate implements ChannelInterceptor {

  private static final Pattern SENDS =
      Pattern.compile("/app/(channels/[0-9a-f-]{36}/(messages|typing)|presence|auth)");

  private record User(String getName) implements Principal {
    @Override
    public String getName() {
      return getName;
    }
  }

  private final AccessTokens tokens;
  private final LiveSessions sessions;

  StompGate(AccessTokens tokens, LiveSessions sessions) {
    this.tokens = tokens;
    this.sessions = sessions;
  }

  @Override
  public org.springframework.messaging.Message<?> preSend(
      org.springframework.messaging.Message<?> message, MessageChannel channel) {
    var frame = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
    if (frame == null || frame.getCommand() == null) {
      return message; // a heartbeat
    }
    try {
      check(frame);
      return message;
    } catch (RuntimeException e) {
      // Spring only logs what we throw here, because it handles the frames of a client in order.
      sessions.end(frame.getSessionId(), StompErrors.code(e));
      return null;
    }
  }

  private void check(StompHeaderAccessor frame) {
    var session = frame.getSessionId();
    switch (frame.getCommand()) {
      case CONNECT, STOMP -> {
        var caller = tokens.fromHeader(frame.getFirstNativeHeader("Authorization"));
        sessions.authenticated(session, caller);
        frame.setUser(new User(caller.userId().toString()));
      }
      case SUBSCRIBE ->
          sessions.subscribe(
              session,
              frame.getSubscriptionId(),
              Destination.parse(frame.getDestination())
                  .orElseThrow(() -> new StompRefusal("NOT_FOUND")));
      case UNSUBSCRIBE -> sessions.unsubscribe(session, frame.getSubscriptionId());
      case SEND -> {
        if (sessions.caller(session).isEmpty()) {
          throw new StompRefusal("UNAUTHENTICATED");
        }
        if (frame.getDestination() == null || !SENDS.matcher(frame.getDestination()).matches()) {
          throw new StompRefusal("NOT_FOUND");
        }
      }
      default -> {
        // DISCONNECT, and what the broker does not support.
      }
    }
  }
}
