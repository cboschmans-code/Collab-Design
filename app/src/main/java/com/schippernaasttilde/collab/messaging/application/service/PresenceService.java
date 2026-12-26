package com.schippernaasttilde.collab.messaging.application.service;

import com.schippernaasttilde.collab.messaging.application.port.in.CheckChannelAccess;
import com.schippernaasttilde.collab.messaging.application.port.in.TrackPresence;
import com.schippernaasttilde.collab.messaging.application.port.out.LiveEventBroadcaster;
import com.schippernaasttilde.collab.messaging.application.port.out.PresenceStore;
import com.schippernaasttilde.collab.messaging.application.port.out.WorkspaceMembership;
import com.schippernaasttilde.collab.messaging.application.view.LiveEvent;
import com.schippernaasttilde.collab.messaging.application.view.PresenceView;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.WorkspaceNotFound;
import com.schippernaasttilde.collab.messaging.domain.model.UserId;
import com.schippernaasttilde.collab.messaging.domain.model.WorkspaceId;
import io.vavr.control.Either;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

public class PresenceService implements TrackPresence {

  /** Clients report every 25 seconds. */
  private static final Duration GONE_AFTER = Duration.ofSeconds(60);

  private final PresenceStore presence;
  private final LiveEventBroadcaster live;
  private final CheckChannelAccess access;
  private final WorkspaceMembership workspaces;
  private final Clock clock;

  public PresenceService(
      PresenceStore presence,
      LiveEventBroadcaster live,
      CheckChannelAccess access,
      WorkspaceMembership workspaces,
      Clock clock) {
    this.presence = presence;
    this.live = live;
    this.access = access;
    this.workspaces = workspaces;
    this.clock = clock;
  }

  @Override
  public void heartbeat(UUID userId, PresenceView.Status status) {
    var joined =
        workspaces.workspacesOf(new UserId(userId)).stream().map(WorkspaceId::value).toList();
    presence
        .seen(userId, joined, status, clock.instant())
        .forEach(it -> live.toWorkspace(it, new LiveEvent.PresenceChanged(userId, status)));
  }

  @Override
  public void typing(UUID userId, UUID channelId) {
    if (access.canPost(userId, channelId)) {
      live.toChannel(channelId, new LiveEvent.Typing(channelId, userId));
    }
  }

  @Override
  public Either<MessagingError, List<PresenceView>> online(UUID userId, UUID workspaceId) {
    return access.isInWorkspace(userId, workspaceId)
        ? Either.right(presence.online(workspaceId, clock.instant().minus(GONE_AFTER)))
        : Either.left(new WorkspaceNotFound());
  }

  @Override
  public void expireStale() {
    presence
        .removeStale(clock.instant().minus(GONE_AFTER))
        .forEach((workspace, users) ->
            users.forEach(user ->
                live.toWorkspace(
                    workspace, new LiveEvent.PresenceChanged(user, PresenceView.Status.OFFLINE))));
  }
}
