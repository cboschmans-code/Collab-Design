package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure;
import com.schippernaasttilde.collab.messaging.application.port.in.TellWorkspaceChangedUseCase;
import com.schippernaasttilde.collab.messaging.application.port.out.LiveEventBroadcaster;
import com.schippernaasttilde.collab.messaging.application.port.out.PermissionCache;
import com.schippernaasttilde.collab.messaging.application.view.LiveEvent;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;

public class TellWorkspaceChangedHandler implements TellWorkspaceChangedUseCase {

  private final LiveEventBroadcaster live;
  private final Workspaces workspaces;
  private final PermissionCache cache;

  public TellWorkspaceChangedHandler(
      LiveEventBroadcaster live, Workspaces workspaces, PermissionCache cache) {
    this.live = live;
    this.workspaces = workspaces;
    this.cache = cache;
  }

  @Override
  @UseCaseTransaction
  public Either<MessagingFailure, Void> handle(TellWorkspaceChanged command) {
    var workspaceId = command.workspaceId();
    var event =
        workspaces.exists(workspaceId)
            ? new LiveEvent.WorkspaceRestored(workspaceId)
            : new LiveEvent.WorkspaceDeleted(workspaceId);
    for (var it : workspaces.everyoneIn(workspaceId)) {
      cache.evict(it, workspaceId);
      live.toUser(it, event);
    }
    return Either.right(null);
  }
}
