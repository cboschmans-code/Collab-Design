package com.schippernaasttilde.collab.assets.domain.factory;

import static org.assertj.core.api.Assertions.assertThat;

import com.schippernaasttilde.collab.assets.domain.model.Owner;
import com.schippernaasttilde.collab.assets.domain.model.OwnerKind;
import com.schippernaasttilde.collab.assets.domain.model.UploadPolicy;
import com.schippernaasttilde.collab.assets.domain.model.UserId;
import com.schippernaasttilde.collab.assets.domain.model.WorkspaceId;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What the factories add to the factory methods of the domain: ids, the time and settings. */
class AssetFactoryTests {

  private static final Instant NOW = Instant.parse("2026-12-28T10:00:00Z");
  private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

  private long lastId;

  @Test
  void createsAnAssetWithinTheSizeLimit() {
    var factory =
        new AssetFactory(new UploadPolicy(100, Duration.ofMinutes(1)), this::nextId, CLOCK);
    var owner = new Owner(OwnerKind.values()[0], id(12));

    var state =
        factory
            .create(new WorkspaceId(id(11)), owner, new UserId(id(13)), "a.png", "image/png", 100)
            .get()
            .state();

    assertThat(state.id()).isEqualTo(id(1));
    assertThat(state.workspaceId()).isEqualTo(id(11));
    assertThat(state.createdAt()).isEqualTo(NOW);
    assertThat(
            factory
                .create(
                    new WorkspaceId(id(11)), owner, new UserId(id(13)), "a.png", "image/png", 101)
                .isInvalid())
        .isTrue();
  }

  private UUID nextId() {
    return id(++lastId);
  }

  private static UUID id(long number) {
    return new UUID(0, number);
  }
}
