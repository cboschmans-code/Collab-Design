package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.CreateChannelUseCase;
import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure;
import com.schippernaasttilde.collab.messaging.application.port.out.ChatQueries;
import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.MemberNotFound;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidRequest;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.NotPermitted;
import com.schippernaasttilde.collab.messaging.domain.factory.ChannelFactory;
import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelRole;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.model.Visibility;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceRole;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelMemberRepository;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.stream.Collectors;

public class CreateChannelHandler implements CreateChannelUseCase {

  private final ChatQueries queries;
  private final ChannelRepository channels;
  private final ChannelMemberRepository members;
  private final Workspaces workspaces;
  private final ChannelAnnouncer announcer;
  private final ChannelNames names;
  private final ChannelFactory factory;

  public CreateChannelHandler(
      ChatQueries queries,
      ChannelRepository channels,
      ChannelMemberRepository members,
      Workspaces workspaces,
      ChannelAnnouncer announcer,
      ChannelNames names,
      ChannelFactory factory) {
    this.queries = queries;
    this.channels = channels;
    this.members = members;
    this.workspaces = workspaces;
    this.announcer = announcer;
    this.names = names;
    this.factory = factory;
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, ChannelView> handle(CreateChannel command) {
    var workspaceId = new WorkspaceId(command.workspaceId());
    var creator = new UserId(command.userId());
    return workspaces
        .requireRole(creator, workspaceId)
        .flatMap(role ->
            role == WorkspaceRole.GUEST
                ? Either.<MessagingError, Channel>left(new NotPermitted())
                : factory
                    .create(
                        workspaceId,
                        command.name(),
                        command.topic(),
                        Visibility.valueOf(command.visibility().name()),
                        creator)
                    .toEither()
                    .mapLeft(errors -> new InvalidRequest(errors.toJavaList())))
        .flatMap(names::requireFree)
        .flatMap(channel -> {
          var others =
              command.memberIds().stream()
                  .map(UserId::new)
                  .collect(Collectors.toCollection(LinkedHashSet::new));
          others.remove(creator);
          if (!workspaces.areMembers(others, workspaceId)) {
            return Either.left(new MemberNotFound());
          }
          channels.save(channel);
          var now = channel.state().createdAt();
          members.add(channel, List.of(creator), ChannelRole.OWNER, now);
          announcer.tellJoined(channel, members.add(channel, others, ChannelRole.MEMBER, now));
          announcer.tellJoined(channel, List.of(creator));
          announcer.publishChange(channel, creator);
          return Either.right(queries.channel(command.userId(), channel.id().value()));
        })
        .mapLeft(MessagingFailures::of);
  }
}
