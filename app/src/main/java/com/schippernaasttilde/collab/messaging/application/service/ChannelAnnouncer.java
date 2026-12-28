package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.ChannelChanged;
import com.schippernaasttilde.collab.messaging.ChannelVisibility;
import com.schippernaasttilde.collab.messaging.application.port.out.IntegrationEventPublisher;
import com.schippernaasttilde.collab.messaging.application.port.out.LiveEventBroadcaster;
import com.schippernaasttilde.collab.messaging.application.view.LiveEvent;
import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import java.time.Clock;
import java.util.List;

/** Tells clients and other modules about a channel that changed. */
public class ChannelAnnouncer {

  private final LiveEventBroadcaster live;
  private final Clock clock;
  private final IntegrationEventPublisher publisher;
  private final IdGenerator ids;

  public ChannelAnnouncer(
      LiveEventBroadcaster live,
      Clock clock,
      IntegrationEventPublisher publisher,
      IdGenerator ids) {
    this.live = live;
    this.clock = clock;
    this.publisher = publisher;
    this.ids = ids;
  }

  void tellJoined(Channel channel, List<UserId> joined) {
    var id = channel.id().value();
    joined.forEach(it -> live.toUser(it.value(), new LiveEvent.MemberJoined(id, it.value())));
  }

  void publishChange(Channel channel, UserId actor) {
    var state = channel.state();
    publisher.publish(
        new ChannelChanged(
            ids.next(),
            clock.instant(),
            state.workspaceId(),
            state.id(),
            state.name(),
            ChannelVisibility.valueOf(state.visibility().name()),
            channel.isArchived(),
            actor.value()));
  }
}
