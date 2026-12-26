package com.schippernaasttilde.collab.worker.adapter.out.modules;

import com.schippernaasttilde.collab.auth.AuditApi;
import com.schippernaasttilde.collab.auth.WorkspaceRetention;
import com.schippernaasttilde.collab.worker.application.port.out.retention.AuditTrail;
import com.schippernaasttilde.collab.worker.application.port.out.retention.Workspaces;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("worker")
class AuthWorkspaces implements Workspaces, AuditTrail {

  private final WorkspaceRetention workspaces;
  private final AuditApi audit;

  AuthWorkspaces(WorkspaceRetention workspaces, AuditApi audit) {
    this.workspaces = workspaces;
    this.audit = audit;
  }

  @Override
  public Set<UUID> underLegalHold() {
    return workspaces.underLegalHold();
  }

  @Override
  public List<UUID> deletedBefore(Instant cutoff) {
    return workspaces.deletedBefore(cutoff);
  }

  @Override
  public void purge(UUID workspaceId) {
    workspaces.purge(workspaceId);
  }

  @Override
  public void purged(UUID workspaceId, String kind, int count) {
    audit.record(
        workspaceId, "RETENTION_PURGED", Map.of("kind", kind, "count", String.valueOf(count)));
  }
}
