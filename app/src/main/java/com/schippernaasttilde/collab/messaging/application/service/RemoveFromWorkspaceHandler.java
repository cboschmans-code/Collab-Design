package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure;
import com.schippernaasttilde.collab.messaging.application.port.in.RemoveFromWorkspaceUseCase;
import com.schippernaasttilde.collab.messaging.application.port.out.LiveEventBroadcaster;
import com.schippernaasttilde.collab.messaging.application.port.out.PermissionCache;
import com.schippernaasttilde.collab.messaging.application.view.LiveEvent;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.messaging.domain.repository.ChannelMemberRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;

public class RemoveFromWorkspaceHandler implements RemoveFromWorkspaceUseCase {

  private final LiveEventBroadcaster live;
  private final ChannelMemberRepository members;
  private final PermissionCache cache;

  public RemoveFromWorkspaceHandler(
      LiveEventBroadcaster live, ChannelMemberRepository members, PermissionCache cache) {
    this.live = live;
    this.members = members;
    this.cache = cache;
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> handle(RemoveFromWorkspace command) {
    var userId = command.userId();
    var workspaceId = command.workspaceId();
    members
        .removeFromWorkspace(new UserId(userId), new WorkspaceId(workspaceId), command.leftAt())
        .forEach(it -> live.toChannel(it.value(), new LiveEvent.MemberLeft(it.value(), userId)));
    live.toUser(userId, new LiveEvent.AccessRevoked(null, workspaceId));
    cache.evict(userId, workspaceId);
    return Either.right(null);
  }
}
