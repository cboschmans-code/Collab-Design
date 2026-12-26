package com.schippernaasttilde.collab.messaging.adapter.in.ws;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.StompSubProtocolErrorHandler;

/** What a client reads when its connection ends. Spring calls it for frames it cannot read. */
@Component
@Profile("app")
class StompErrors extends StompSubProtocolErrorHandler {

  private static final Logger LOG = LoggerFactory.getLogger(StompErrors.class);

  @Override
  public org.springframework.messaging.Message<byte[]> handleClientMessageProcessingError(
      org.springframework.messaging.Message<byte[]> message, Throwable error) {
    return frame(code(error), null);
  }

  static String code(Throwable error) {
    for (var cause = error; cause != null; cause = cause.getCause()) {
      if (cause instanceof StompRefusal refusal) {
        return refusal.code();
      }
      if (cause instanceof org.springframework.dao.DataAccessException
          || cause instanceof org.springframework.transaction.TransactionException) {
        LOG.warn("Ends a connection: {}", cause.toString());
        return "UNAVAILABLE";
      }
    }
    LOG.warn("Ends a connection", error);
    return "INVALID_REQUEST";
  }

  static org.springframework.messaging.Message<byte[]> frame(String code, String sessionId) {
    var headers = StompHeaderAccessor.create(StompCommand.ERROR);
    headers.setMessage(code);
    headers.setSessionId(sessionId);
    headers.setLeaveMutable(true);
    return MessageBuilder.createMessage(new byte[0], headers.getMessageHeaders());
  }
}
