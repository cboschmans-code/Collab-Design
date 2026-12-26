package com.schippernaasttilde.collab.messaging.adapter.in.ws;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Profile;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketTransportRegistration;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;

/** STOMP on /ws/chat, with Spring's own broker for the clients of this instance. */
@Configuration(proxyBeanMethods = false)
@Profile("app")
@EnableWebSocketMessageBroker
class WebSocketConfiguration implements WebSocketMessageBrokerConfigurer {

  /** 40,000 characters, each written as a JSON escape, and the rest of the frame. */
  private static final int MAX_MESSAGE_BYTES = 256 * 1024;

  /**
   * For how many destinations the broker remembers who listens. Each connection has two of its own.
   * With more destinations than this (Spring: 1,024), it searches all connections at every event,
   * and falls behind by many seconds.
   */
  private static final int REMEMBERED_DESTINATIONS = 50_000;

  private static final int SEND_BUFFER_BYTES = 512 * 1024;
  private static final int SEND_TIME_MS = 10_000;

  private final StompGate gate;
  private final StompErrors errors;
  private final LiveSessions sessions;
  private final TaskScheduler heartbeats;
  private final String allowedOrigin;
  private final int heartbeatMs;

  WebSocketConfiguration(
      StompGate gate,
      StompErrors errors,
      LiveSessions sessions,
      @Lazy @Qualifier("messageBrokerTaskScheduler") TaskScheduler heartbeats,
      @Value("${collab.messaging.web-socket.allowed-origin}") String allowedOrigin,
      @Value("${collab.messaging.web-socket.heartbeat-ms}") int heartbeatMs) {
    this.gate = gate;
    this.errors = errors;
    this.sessions = sessions;
    this.heartbeats = heartbeats;
    this.allowedOrigin = allowedOrigin;
    this.heartbeatMs = heartbeatMs;
  }

  @Override
  public void registerStompEndpoints(StompEndpointRegistry registry) {
    registry.addEndpoint("/ws/chat").setAllowedOrigins(allowedOrigin);
    registry.setErrorHandler(errors);
    registry.setPreserveReceiveOrder(true);
  }

  @Override
  public void configureMessageBroker(MessageBrokerRegistry registry) {
    registry.setApplicationDestinationPrefixes("/app");
    registry.setPreservePublishOrder(true);
    registry.setCacheLimit(REMEMBERED_DESTINATIONS);
    registry
        .enableSimpleBroker("/topic", "/queue")
        .setHeartbeatValue(new long[] {heartbeatMs, heartbeatMs})
        .setTaskScheduler(heartbeats);
  }

  @Override
  public void configureClientInboundChannel(ChannelRegistration registration) {
    registration.interceptors(gate);
  }

  @Override
  public void configureWebSocketTransport(WebSocketTransportRegistration registration) {
    registration
        .setMessageSizeLimit(MAX_MESSAGE_BYTES)
        .setSendBufferSizeLimit(SEND_BUFFER_BYTES)
        .setSendTimeLimit(SEND_TIME_MS)
        .addDecoratorFactory(handler ->
            new WebSocketHandlerDecorator(handler) {
              /**
               * Tomcat reserves room for the longest message that it hands over in one piece, for
               * every connection: half a megabyte each. In parts, 8 KB is enough. Spring's STOMP
               * decoder puts them together again, up to the size limit above.
               */
              @Override
              public boolean supportsPartialMessages() {
                return true;
              }

              @Override
              public void afterConnectionEstablished(WebSocketSession session) throws Exception {
                sessions.opened(session);
                super.afterConnectionEstablished(session);
              }

              @Override
              public void afterConnectionClosed(WebSocketSession session, CloseStatus status)
                  throws Exception {
                sessions.closed(session.getId());
                super.afterConnectionClosed(session, status);
              }
            });
  }
}
