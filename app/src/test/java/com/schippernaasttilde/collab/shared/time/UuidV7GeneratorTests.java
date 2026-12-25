package com.schippernaasttilde.collab.shared.time;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class UuidV7GeneratorTests {

  @Test
  void carriesTheTimestampVersionAndVariant() {
    var now = Instant.parse("2026-12-25T12:00:00.123Z");

    var id = new UuidV7Generator(Clock.fixed(now, ZoneOffset.UTC)).next();

    assertThat(id.getMostSignificantBits() >>> 16).isEqualTo(now.toEpochMilli());
    assertThat(id.version()).isEqualTo(7);
    assertThat(id.variant()).isEqualTo(2);
  }
}
