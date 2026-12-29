package com.schippernaasttilde.collab.canvas.adapter.in.events;

import com.schippernaasttilde.collab.auth.MemberRemoved;
import com.schippernaasttilde.collab.canvas.application.port.in.ForgetMemberUseCase;
import com.schippernaasttilde.collab.canvas.application.port.in.ForgetMemberUseCase.ForgetMember;
import org.springframework.context.annotation.Profile;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component("canvasWorkspaceListener")
@Profile("app")
class WorkspaceListener {

  private final ForgetMemberUseCase forgetMember;

  WorkspaceListener(ForgetMemberUseCase forgetMember) {
    this.forgetMember = forgetMember;
  }

  @ApplicationModuleListener
  void on(MemberRemoved event) {
    forgetMember.handle(new ForgetMember(event.userId(), event.workspaceId(), event.occurredAt()));
  }
}
