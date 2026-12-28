package com.schippernaasttilde.collab.messaging.domain.factory;

import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.ClientMessageId;
import com.schippernaasttilde.collab.messaging.domain.model.Mentions;
import com.schippernaasttilde.collab.messaging.domain.model.Message;
import com.schippernaasttilde.collab.messaging.domain.model.MessageId;
import com.schippernaasttilde.collab.messaging.domain.model.MessageText;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import org.jmolecules.ddd.annotation.Factory;

/** Gives a new message its id and time. */
@Factory
public class MessageFactory {

  private final IdGenerator ids;
  private final Clock clock;

  public MessageFactory(IdGenerator ids, Clock clock) {
    this.ids = ids;
    this.clock = clock;
  }

  /**
   * @param threadRoot null when this is not a reply
   */
  public Either<MessagingError, Message> post(
      Channel channel,
      Message threadRoot,
      UserId author,
      ClientMessageId clientId,
      MessageText text,
      Mentions mentions,
      List<UUID> assetIds) {
    return Message.post(
        new MessageId(ids.next()),
        channel,
        threadRoot,
        author,
        clientId,
        text,
        mentions,
        assetIds,
        clock.instant());
  }
}
