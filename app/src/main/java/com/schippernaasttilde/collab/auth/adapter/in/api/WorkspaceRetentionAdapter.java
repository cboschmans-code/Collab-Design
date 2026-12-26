package com.schippernaasttilde.collab.auth.adapter.in.api;

import com.schippernaasttilde.collab.auth.AuditApi;
import com.schippernaasttilde.collab.auth.WorkspaceRetention;
import com.schippernaasttilde.collab.auth.application.port.in.RecordAudit;
import com.schippernaasttilde.collab.auth.application.port.in.RetainWorkspaces;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class WorkspaceRetentionAdapter implements WorkspaceRetention, AuditApi {

  private final RetainWorkspaces workspaces;
  private final RecordAudit audit;

  WorkspaceRetentionAdapter(RetainWorkspaces workspaces, RecordAudit audit) {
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
  public void record(UUID workspaceId, String action, Map<String, String> details) {
    audit.record(workspaceId, null, action, details);
  }

  @Override
  public void record(UUID workspaceId, UUID actorId, String action, Map<String, String> details) {
    audit.record(workspaceId, actorId, action, details);
  }
}
