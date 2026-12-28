package com.schippernaasttilde.collab.worker.application.service.push;

import static org.assertj.core.api.Assertions.assertThat;

import com.schippernaasttilde.collab.worker.application.port.out.push.PushSubscriptionRecord;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Every value in a record differs, so that a swap of two fields shows. */
class PushSubscriptionRecordMapperTests {

  @Test
  void keepsABrowser() {
    var stored =
        new PushSubscriptionRecord(
            new UUID(0, 1), new UUID(0, 2), "endpoint", "A".repeat(87), "A".repeat(22));
    var subscription = PushSubscriptionRecordMapper.toDomain(stored);
    assertThat(subscription).usingRecursiveComparison().isEqualTo(stored);
    assertThat(PushSubscriptionRecordMapper.toRecord(subscription)).isEqualTo(stored);
  }
}
