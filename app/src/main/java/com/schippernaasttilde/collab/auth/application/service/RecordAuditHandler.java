package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.RecordAudit;
import com.schippernaasttilde.collab.auth.application.port.out.AuditLog;
import com.schippernaasttilde.collab.auth.application.view.AuditEntryView;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import java.time.Clock;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** In both roles, like the module API that uses it. */
@Service
class RecordAuditHandler implements RecordAudit {

  private final AuditLog audit;
  private final IdGenerator ids;
  private final Clock clock;

  RecordAuditHandler(AuditLog audit, IdGenerator ids, Clock clock) {
    this.audit = audit;
    this.ids = ids;
    this.clock = clock;
  }

  @Override
  @UseCaseTransaction
  public void record(UUID workspaceId, UUID actorId, String action, Map<String, String> details) {
    audit.record(
        workspaceId,
        new AuditEntryView(ids.next(), action, actorId, null, details, clock.instant()));
  }
}
