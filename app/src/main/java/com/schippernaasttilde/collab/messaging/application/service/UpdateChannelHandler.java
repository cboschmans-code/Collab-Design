package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure;
import com.schippernaasttilde.collab.messaging.application.port.in.UpdateChannelUseCase;
import com.schippernaasttilde.collab.messaging.application.port.out.ChatQueries;
import com.schippernaasttilde.collab.messaging.application.port.out.LiveEventBroadcaster;
import com.schippernaasttilde.collab.messaging.application.view.LiveEvent;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.ChannelNotFound;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.NotPermitted;
import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.Objects;

public class UpdateChannelHandler implements UpdateChannelUseCase {

  private final ChannelGate gate;
  private final ChatQueries queries;
  private final LiveEventBroadcaster live;
  private final Clock clock;
  private final ChannelRepository channels;
  private final ChannelAnnouncer announcer;
  private final ChannelNames names;

  public UpdateChannelHandler(
      ChannelGate gate,
      ChatQueries queries,
      LiveEventBroadcaster live,
      Clock clock,
      ChannelRepository channels,
      ChannelAnnouncer announcer,
      ChannelNames names) {
    this.gate = gate;
    this.queries = queries;
    this.live = live;
    this.clock = clock;
    this.channels = channels;
    this.announcer = announcer;
    this.names = names;
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> handle(UpdateChannel command) {
    return gate.lockForChange(command.userId(), command.channelId())
        .<Void>flatMap(access -> {
          var channel = access.channel();
          if (!access.canManage()) {
            return Either.left(
                access.canRead() ? new NotPermitted() : new ChannelNotFound(channel.id()));
          }
          var before = channel.state();
          return channel
              .update(command.name(), command.topic(), command.archived(), clock.instant())
              .flatMap(ok -> {
                var after = channel.state();
                var renamed = !Objects.equals(before.name(), after.name());
                return renamed
                    ? names.requireFree(channel)
                    : Either.<MessagingError, Channel>right(channel);
              })
              .map(ok -> {
                channels.save(channel);
                var after = channel.state();
                if (!Objects.equals(before.name(), after.name())
                    || !Objects.equals(before.archivedAt(), after.archivedAt())) {
                  announcer.publishChange(channel, new UserId(command.userId()));
                }
                if (!sameToReaders(before, after)) {
                  live.toChannel(
                      command.channelId(),
                      new LiveEvent.ChannelUpdated(
                          queries.channel(command.userId(), command.channelId())));
                }
                return null;
              });
        })
        .mapLeft(MessagingFailures::of);
  }

  private static boolean sameToReaders(Channel.State before, Channel.State after) {
    return Objects.equals(before.name(), after.name())
        && Objects.equals(before.topic(), after.topic())
        && Objects.equals(before.archivedAt(), after.archivedAt());
  }
}
