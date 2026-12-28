package com.schippernaasttilde.collab.messaging.domain.factory;

import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput;
import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelId;
import com.schippernaasttilde.collab.messaging.domain.model.DmKey;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.model.Visibility;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
import java.time.Clock;
import org.jmolecules.ddd.annotation.Factory;

/** Gives a new channel or direct message its id and time. */
@Factory
public class ChannelFactory {

  private final IdGenerator ids;
  private final Clock clock;

  public ChannelFactory(IdGenerator ids, Clock clock) {
    this.ids = ids;
    this.clock = clock;
  }

  public Validation<Seq<InvalidInput>, Channel> create(
      WorkspaceId workspaceId, String name, String topic, Visibility visibility, UserId creator) {
    return Channel.validateThenCreate(
        new ChannelId(ids.next()), workspaceId, name, topic, visibility, creator, clock.instant());
  }

  public Channel dm(WorkspaceId workspaceId, DmKey key, UserId creator) {
    return Channel.dm(new ChannelId(ids.next()), workspaceId, key, creator, clock.instant());
  }
}
