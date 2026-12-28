package com.schippernaasttilde.collab.messaging.adapter.in.events;

import com.schippernaasttilde.collab.auth.MemberRemoved;
import com.schippernaasttilde.collab.auth.WorkspaceDeleted;
import com.schippernaasttilde.collab.auth.WorkspaceRestored;
import com.schippernaasttilde.collab.messaging.application.port.in.ManageChannelMembers;
import com.schippernaasttilde.collab.messaging.application.port.in.ManageChannelMembers.RemoveFromWorkspace;
import com.schippernaasttilde.collab.messaging.application.port.in.ManageChannelMembers.TellWorkspaceChanged;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component
@Profile("app")
class WorkspaceListener {

  private final ManageChannelMembers members;

  WorkspaceListener(ManageChannelMembers members) {
    this.members = members;
  }

  @ApplicationModuleListener
  void on(MemberRemoved event) {
    members
        .removeFromWorkspace(
            new RemoveFromWorkspace(event.userId(), event.workspaceId(), event.occurredAt()))
        .getOrElseThrow(error -> new IllegalStateException("Cannot remove a member: " + error));
  }

  @ApplicationModuleListener
  void on(WorkspaceDeleted event) {
    tellChanged(event.workspaceId());
  }

  @ApplicationModuleListener
  void on(WorkspaceRestored event) {
    tellChanged(event.workspaceId());
  }

  private void tellChanged(UUID workspaceId) {
    members
        .tellWorkspaceChanged(new TellWorkspaceChanged(workspaceId))
        .getOrElseThrow(error -> new IllegalStateException("Cannot tell the members: " + error));
  }
}
