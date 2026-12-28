package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure;
import com.schippernaasttilde.collab.messaging.application.port.in.OpenDmUseCase;
import com.schippernaasttilde.collab.messaging.application.port.out.ChatQueries;
import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.ChannelError.MemberNotFound;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.NotPermitted;
import com.schippernaasttilde.collab.messaging.domain.factory.ChannelFactory;
import com.schippernaasttilde.collab.messaging.domain.model.Channel;
import com.schippernaasttilde.collab.messaging.domain.model.ChannelRole;
import com.schippernaasttilde.collab.messaging.domain.model.DmKey;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceRole;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelMemberRepository;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

public class OpenDmHandler implements OpenDmUseCase {

  private final ChatQueries queries;
  private final Clock clock;
  private final ChannelRepository channels;
  private final ChannelMemberRepository members;
  private final Workspaces workspaces;
  private final ChatPolicy policy;
  private final ChannelAnnouncer announcer;
  private final ChannelFactory factory;

  public OpenDmHandler(
      ChatQueries queries,
      Clock clock,
      ChannelRepository channels,
      ChannelMemberRepository members,
      Workspaces workspaces,
      ChatPolicy policy,
      ChannelAnnouncer announcer,
      ChannelFactory factory) {
    this.queries = queries;
    this.clock = clock;
    this.channels = channels;
    this.members = members;
    this.workspaces = workspaces;
    this.policy = policy;
    this.announcer = announcer;
    this.factory = factory;
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, ChannelView> handle(OpenDm command) {
    var workspace = new WorkspaceId(command.workspaceId());
    var caller = new UserId(command.userId());
    var others =
        command.others().stream()
            .map(UserId::new)
            .collect(Collectors.toCollection(LinkedHashSet::new));
    var everyone = new LinkedHashSet<>(others);
    everyone.add(caller);
    return workspaces
        .requireRole(caller, workspace)
        .flatMap(role ->
            DmKey.validateThenCreate(everyone, policy.maxDmMembers())
                .toEither()
                .<MessagingError>mapLeft(error -> error)
                .flatMap(key -> openDm(workspace, key, caller, role, others)))
        .mapLeft(MessagingFailures::of);
  }

  private Either<MessagingError, ChannelView> openDm(
      WorkspaceId workspace, DmKey key, UserId caller, WorkspaceRole role, Set<UserId> others) {
    if (!workspaces.areMembers(others, workspace)) {
      return Either.left(new MemberNotFound());
    }
    var existing = channels.findDm(workspace, key);
    if (existing.isEmpty() && role == WorkspaceRole.GUEST && !knows(caller, workspace, others)) {
      return Either.left(new NotPermitted());
    }
    var dm = existing.orElseGet(() -> startDm(workspace, key, caller));
    // Also for an existing one: someone may have left the workspace and come back.
    var everyone = new LinkedHashSet<>(others);
    everyone.add(caller);
    announcer.tellJoined(dm, members.add(dm, everyone, ChannelRole.MEMBER, clock.instant()));
    return Either.right(queries.channel(caller.value(), dm.id().value()));
  }

  private Channel startDm(WorkspaceId workspace, DmKey key, UserId caller) {
    var dm = factory.dm(workspace, key, caller);
    channels.save(dm);
    announcer.publishChange(dm, caller);
    return dm;
  }

  private boolean knows(UserId caller, WorkspaceId workspace, Set<UserId> others) {
    var ids = others.stream().map(UserId::value).collect(java.util.stream.Collectors.toSet());
    return queries.shareChannels(caller.value(), workspace.value(), ids);
  }
}
