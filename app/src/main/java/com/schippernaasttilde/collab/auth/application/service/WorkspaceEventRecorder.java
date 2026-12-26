package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.MemberAdded;
import com.schippernaasttilde.collab.auth.MemberRemoved;
import com.schippernaasttilde.collab.auth.RoleChanged;
import com.schippernaasttilde.collab.auth.WorkspaceDeleted;
import com.schippernaasttilde.collab.auth.WorkspaceRestored;
import com.schippernaasttilde.collab.auth.application.port.out.AuditLog;
import com.schippernaasttilde.collab.auth.application.port.out.IntegrationEventPublisher;
import com.schippernaasttilde.collab.auth.application.view.AuditEntryView;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceEvent;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceEvent.Created;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceEvent.Deleted;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceEvent.InvitationAccepted;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceEvent.InvitationRevoked;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceEvent.InvitationSent;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceEvent.LegalHoldChanged;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceEvent.MemberJoined;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceEvent.MemberLeft;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceEvent.MemberRoleChanged;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceEvent.Renamed;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceEvent.Restored;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Turns what happened into audit entries, and into events for other modules. */
public class WorkspaceEventRecorder {

  private final AuditLog auditLog;
  private final IntegrationEventPublisher publisher;
  private final IdGenerator ids;
  private final Clock clock;

  public WorkspaceEventRecorder(
      AuditLog auditLog, IntegrationEventPublisher publisher, IdGenerator ids, Clock clock) {
    this.auditLog = auditLog;
    this.publisher = publisher;
    this.ids = ids;
    this.clock = clock;
  }

  void record(List<WorkspaceEvent> events) {
    for (var event : events) {
      audit(event);
      publish(event);
    }
  }

  private void audit(WorkspaceEvent event) {
    switch (event) {
      case Created it -> audit(it, "WORKSPACE_CREATED", null, Map.of("name", it.name().value()));
      case Renamed it ->
          audit(
              it,
              "WORKSPACE_RENAMED",
              null,
              Map.of("from", it.from().value(), "to", it.to().value()));
      case Deleted it -> audit(it, "WORKSPACE_DELETED", null, Map.of());
      case Restored it -> audit(it, "WORKSPACE_RESTORED", null, Map.of());
      case LegalHoldChanged it ->
          it.reason()
              .ifPresentOrElse(
                  reason -> audit(it, "LEGAL_HOLD_SET", null, Map.of("reason", reason)),
                  () -> audit(it, "LEGAL_HOLD_LIFTED", null, Map.of()));
      case MemberJoined it ->
          audit(it, "MEMBER_ADDED", it.userId().value(), Map.of("role", it.role().name()));
      case MemberLeft it -> audit(it, "MEMBER_REMOVED", it.userId().value(), Map.of());
      case MemberRoleChanged it ->
          audit(
              it,
              "ROLE_CHANGED",
              it.userId().value(),
              Map.of("from", it.from().name(), "to", it.to().name()));
      case InvitationSent it ->
          audit(
              it,
              "INVITATION_SENT",
              it.invitationId().value(),
              Map.of("email", it.email().value(), "role", it.role().name()));
      case InvitationRevoked it ->
          audit(
              it,
              "INVITATION_REVOKED",
              it.invitationId().value(),
              Map.of("email", it.email().value()));
      case InvitationAccepted it ->
          audit(
              it,
              "INVITATION_ACCEPTED",
              it.invitationId().value(),
              Map.of("email", it.email().value()));
    }
  }

  private void audit(
      WorkspaceEvent event, String action, UUID targetId, Map<String, String> details) {
    auditLog.record(
        event.workspaceId().value(),
        new AuditEntryView(
            ids.next(), action, event.actor().value(), targetId, details, clock.instant()));
  }

  private void publish(WorkspaceEvent event) {
    var workspaceId = event.workspaceId().value();
    var actor = event.actor().value();
    switch (event) {
      case MemberJoined it ->
          publisher.publish(
              new MemberAdded(
                  ids.next(),
                  clock.instant(),
                  workspaceId,
                  it.userId().value(),
                  Roles.toApi(it.role()),
                  actor));
      case MemberLeft it ->
          publisher.publish(
              new MemberRemoved(
                  ids.next(), clock.instant(), workspaceId, it.userId().value(), actor));
      case MemberRoleChanged it ->
          publisher.publish(
              new RoleChanged(
                  ids.next(),
                  clock.instant(),
                  workspaceId,
                  it.userId().value(),
                  Roles.toApi(it.to()),
                  actor));
      case Deleted it ->
          publisher.publish(new WorkspaceDeleted(ids.next(), clock.instant(), workspaceId, actor));
      case Restored it ->
          publisher.publish(new WorkspaceRestored(ids.next(), clock.instant(), workspaceId, actor));
      case Created it -> {}
      case Renamed it -> {}
      case LegalHoldChanged it -> {}
      case InvitationSent it -> {}
      case InvitationRevoked it -> {}
      case InvitationAccepted it -> {}
    }
  }
}
