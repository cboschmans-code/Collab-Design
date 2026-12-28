package com.schippernaasttilde.collab.messaging.adapter.in.ws;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.schippernaasttilde.collab.messaging.adapter.in.web.SendMetrics;
import com.schippernaasttilde.collab.messaging.adapter.in.ws.ChatSocketController.Ack;
import com.schippernaasttilde.collab.messaging.adapter.in.ws.ChatSocketController.NewMessage;
import com.schippernaasttilde.collab.messaging.application.port.in.SendMessageUseCase;
import com.schippernaasttilde.collab.shared.ratelimit.RateLimits;
import com.schippernaasttilde.collab.shared.web.Problems;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.ErrorResponseException;

/** What a client hears when it is not its own fault: only UNAVAILABLE is worth a retry. */
class ChatSocketControllerTests {

  private final SendMessageUseCase messages = mock();
  private final RateLimits rateLimits = mock();
  private final SendMetrics metrics = mock();
  private final UUID clientId = UUID.randomUUID();
  private final ChatSocketController controller =
      new ChatSocketController(messages, mock(), mock(), mock(), rateLimits, metrics, 5);

  @BeforeEach
  void measureNothing() {
    when(metrics.measure(any(), any())).thenAnswer(it -> it.<Supplier<Object>>getArgument(0).get());
  }

  @Test
  void asksForARetryWhenTheDatabaseDoesNotAnswer() {
    when(messages.handle(any()))
        .thenThrow(new CannotCreateTransactionException("down"))
        .thenThrow(new QueryTimeoutException("slow"))
        .thenThrow(new IllegalStateException("a bug"));

    assertThat(send()).isEqualTo(new Ack(clientId, null, null, "UNAVAILABLE"));
    assertThat(send().error()).isEqualTo("UNAVAILABLE");
    assertThat(send().error()).isEqualTo("INTERNAL_SERVER_ERROR");
  }

  @Test
  void reportsTheRateLimit() {
    var status = HttpStatus.TOO_MANY_REQUESTS;
    doThrow(new ErrorResponseException(status, Problems.of(status, "RATE_LIMITED"), null))
        .when(rateLimits)
        .check(eq("message-sends"), any(), anyInt(), any());
    assertThat(send().error()).isEqualTo("RATE_LIMITED");
  }

  private Ack send() {
    var user = UUID.randomUUID().toString();
    return controller.send(
        UUID.randomUUID(), new NewMessage(clientId, "hi", null, null), () -> user);
  }
}
