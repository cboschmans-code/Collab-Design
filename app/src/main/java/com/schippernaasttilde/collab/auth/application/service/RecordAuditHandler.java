package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.RecordAuditUseCase;
import com.schippernaasttilde.collab.auth.application.port.out.AuditLog;
import com.schippernaasttilde.collab.auth.application.view.AuditEntryView;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import java.time.Clock;
import org.springframework.stereotype.Service;

/** In both roles, like the module API that uses it. */
@Service
class RecordAuditHandler implements RecordAuditUseCase {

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
  public void handle(RecordAudit command) {
    audit.record(
        command.workspaceId(),
        new AuditEntryView(
            ids.next(),
            command.action(),
            command.actorId(),
            null,
            command.details(),
            clock.instant()));
  }
}
