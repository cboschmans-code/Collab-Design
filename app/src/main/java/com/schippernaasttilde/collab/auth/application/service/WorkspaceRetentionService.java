package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.RecordAudit;
import com.schippernaasttilde.collab.auth.application.port.in.RetainWorkspaces;
import com.schippernaasttilde.collab.auth.application.port.out.AuditLog;
import com.schippernaasttilde.collab.auth.application.port.out.WorkspacePurge;
import com.schippernaasttilde.collab.auth.application.view.AuditEntryView;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** In both roles, like the module API that uses it. */
@Service
class WorkspaceRetentionService implements RetainWorkspaces, RecordAudit {

  private final WorkspacePurge workspaces;
  private final AuditLog audit;
  private final IdGenerator ids;
  private final Clock clock;

  WorkspaceRetentionService(
      WorkspacePurge workspaces, AuditLog audit, IdGenerator ids, Clock clock) {
    this.workspaces = workspaces;
    this.audit = audit;
    this.ids = ids;
    this.clock = clock;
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
  @UseCaseTransaction
  public void purge(UUID workspaceId) {
    workspaces.purge(workspaceId);
  }

  @Override
  @UseCaseTransaction
  public void record(UUID workspaceId, UUID actorId, String action, Map<String, String> details) {
    audit.record(
        workspaceId,
        new AuditEntryView(ids.next(), action, actorId, null, details, clock.instant()));
  }
}
