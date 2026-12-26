package com.schippernaasttilde.collab.messaging.adapter.in.web;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Counts sent messages, over REST and STOMP together. */
@Component
@Profile("app")
public class SendMetrics {

  private final MeterRegistry meters;
  private final Timer latency;

  SendMetrics(MeterRegistry meters) {
    this.meters = meters;
    latency =
        Timer.builder("chat.send.latency")
            .description("From receiving a message to the answer")
            .publishPercentileHistogram()
            .register(meters);
  }

  /**
   * @param errorCode null when it was sent
   */
  public <T> T measure(Supplier<T> send, Function<T, String> errorCode) {
    var result = latency.record(send);
    var error = errorCode.apply(result);
    if (error == null) {
      meters.counter("chat.messages.sent").increment();
    } else {
      meters.counter("chat.send.errors", "code", error).increment();
    }
    return result;
  }
}
