package com.schippernaasttilde.collab.messaging.adapter.in.events;

import com.schippernaasttilde.collab.auth.MemberRemoved;
import com.schippernaasttilde.collab.auth.WorkspaceDeleted;
import com.schippernaasttilde.collab.auth.WorkspaceRestored;
import com.schippernaasttilde.collab.messaging.application.port.in.RemoveFromWorkspaceUseCase;
import com.schippernaasttilde.collab.messaging.application.port.in.RemoveFromWorkspaceUseCase.RemoveFromWorkspace;
import com.schippernaasttilde.collab.messaging.application.port.in.TellWorkspaceChangedUseCase;
import com.schippernaasttilde.collab.messaging.application.port.in.TellWorkspaceChangedUseCase.TellWorkspaceChanged;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component
@Profile("app")
class WorkspaceListener {

  private final RemoveFromWorkspaceUseCase removeFromWorkspace;
  private final TellWorkspaceChangedUseCase tellWorkspaceChanged;

  WorkspaceListener(
      RemoveFromWorkspaceUseCase removeFromWorkspace,
      TellWorkspaceChangedUseCase tellWorkspaceChanged) {
    this.removeFromWorkspace = removeFromWorkspace;
    this.tellWorkspaceChanged = tellWorkspaceChanged;
  }

  @ApplicationModuleListener
  void on(MemberRemoved event) {
    removeFromWorkspace
        .handle(new RemoveFromWorkspace(event.userId(), event.workspaceId(), event.occurredAt()))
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
    tellWorkspaceChanged
        .handle(new TellWorkspaceChanged(workspaceId))
        .getOrElseThrow(error -> new IllegalStateException("Cannot tell the members: " + error));
  }
}
