package com.schippernaasttilde.collab.canvas.adapter.out.modules;

import com.schippernaasttilde.collab.auth.AuditApi;
import com.schippernaasttilde.collab.canvas.application.port.out.AuditTrail;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
class AuthAuditTrail implements AuditTrail {

  private final AuditApi audit;

  AuthAuditTrail(AuditApi audit) {
    this.audit = audit;
  }

  @Override
  public void record(
      WorkspaceId workspaceId, UserId actor, String action, Map<String, String> details) {
    audit.record(workspaceId.value(), actor.value(), action, details);
  }
}
