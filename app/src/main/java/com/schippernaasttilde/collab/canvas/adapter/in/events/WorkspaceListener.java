package com.schippernaasttilde.collab.canvas.adapter.in.events;

import com.schippernaasttilde.collab.auth.MemberRemoved;
import com.schippernaasttilde.collab.canvas.application.port.in.ShareDocuments;
import org.springframework.context.annotation.Profile;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component("canvasWorkspaceListener")
@Profile("app")
class WorkspaceListener {

  private final ShareDocuments sharing;

  WorkspaceListener(ShareDocuments sharing) {
    this.sharing = sharing;
  }

  @ApplicationModuleListener
  void on(MemberRemoved event) {
    sharing.forgetMember(event.userId(), event.workspaceId(), event.occurredAt());
  }
}
