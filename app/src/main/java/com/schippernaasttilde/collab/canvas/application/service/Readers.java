package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.out.ChannelMembership;
import com.schippernaasttilde.collab.canvas.application.port.out.DocumentQueries;
import com.schippernaasttilde.collab.canvas.application.port.out.WorkspaceMembership;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import java.util.Optional;
import java.util.UUID;

final class Readers {

  private Readers() {}

  /** Empty for someone outside the workspace. */
  static Optional<DocumentQueries.Reader> find(
      Workspaces workspaces, ChannelMembership channels, UUID userId, UUID workspaceId) {
    var user = new UserId(userId);
    return workspaces
        .roleOf(user, new WorkspaceId(workspaceId))
        .map(role ->
            new DocumentQueries.Reader(
                userId,
                workspaceId,
                WorkspaceMembership.Role.valueOf(role.name()),
                channels.joinedBy(userId)));
  }
}
