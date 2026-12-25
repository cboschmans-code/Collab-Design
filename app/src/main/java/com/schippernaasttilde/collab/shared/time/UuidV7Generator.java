package com.schippernaasttilde.collab.shared.time;

import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.UUID;

/** RFC 9562 UUIDv7: a 48-bit millisecond timestamp followed by random bits. */
public final class UuidV7Generator implements IdGenerator {

  private final Clock clock;
  private final SecureRandom random = new SecureRandom();

  public UuidV7Generator(Clock clock) {
    this.clock = clock;
  }

  @Override
  public UUID next() {
    long high = (clock.millis() << 16) | 0x7000L | random.nextInt(1 << 12);
    long low = (random.nextLong() & 0x3FFF_FFFF_FFFF_FFFFL) | 0x8000_0000_0000_0000L;
    return new UUID(high, low);
  }
}
