package com.schippernaasttilde.collab.messaging.domain.factory;

import static org.assertj.core.api.Assertions.assertThat;

import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.ClientMessageId;
import com.schippernaasttilde.collab.messaging.domain.model.DmKey;
import com.schippernaasttilde.collab.messaging.domain.model.Mentions;
import com.schippernaasttilde.collab.messaging.domain.model.MessageText;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.model.Visibility;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What the factories add to the factory methods of the domain: ids, the time and settings. */
class MessagingFactoryTests {

  private static final Instant NOW = Instant.parse("2026-12-28T10:00:00Z");
  private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

  private long lastId;

  @Test
  void createsAChannel() {
    var state = channel().state();

    assertThat(state.id()).isEqualTo(id(1));
    assertThat(state.name()).isEqualTo("general");
    assertThat(state.createdAt()).isEqualTo(NOW);
  }

  @Test
  void createsADirectMessage() {
    var ada = new UserId(id(12));
    var key = DmKey.validateThenCreate(List.of(ada, new UserId(id(13))), 9).get();

    var dm = new ChannelFactory(this::nextId, CLOCK).dm(new WorkspaceId(id(11)), key, ada);

    assertThat(dm.isDm()).isTrue();
    assertThat(dm.id().value()).isEqualTo(id(1));
    assertThat(dm.state().createdAt()).isEqualTo(NOW);
  }

  @Test
  void postsAMessage() {
    var state =
        new MessageFactory(this::nextId, CLOCK)
            .post(
                channel(),
                null,
                new UserId(id(12)),
                new ClientMessageId(id(14)),
                new MessageText("Hello"),
                new Mentions(Set.of(), false),
                List.of(id(15)))
            .get()
            .state();

    assertThat(state.id()).isEqualTo(id(2));
    assertThat(state.channelId()).isEqualTo(id(1));
    assertThat(state.text()).isEqualTo("Hello");
    assertThat(state.assetIds()).containsExactly(id(15));
    assertThat(state.createdAt()).isEqualTo(NOW);
  }

  private Channel channel() {
    return new ChannelFactory(this::nextId, CLOCK)
        .create(new WorkspaceId(id(11)), "general", null, Visibility.PUBLIC, new UserId(id(12)))
        .get();
  }

  private UUID nextId() {
    return id(++lastId);
  }

  private static UUID id(long number) {
    return new UUID(0, number);
  }
}
