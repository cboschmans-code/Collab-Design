package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.out.WorkspaceRecord;
import com.schippernaasttilde.collab.auth.domain.model.Workspace;

/** Between an aggregate and its stored record. Written by hand: this layer uses no MapStruct. */
final class WorkspaceRecordMapper {

  private WorkspaceRecordMapper() {}

  static WorkspaceRecord toRecord(Workspace workspace) {
    var state = workspace.state();
    return new WorkspaceRecord(
        state.id(),
        state.name(),
        state.slug(),
        state.createdBy(),
        state.legalHold(),
        state.legalHoldReason(),
        state.legalHoldSetBy(),
        state.legalHoldSetAt(),
        state.deletedAt(),
        state.createdAt(),
        state.updatedAt(),
        state.version());
  }

  static Workspace toDomain(WorkspaceRecord stored) {
    return Workspace.restore(
        new Workspace.State(
            stored.id(),
            stored.name(),
            stored.slug(),
            stored.createdBy(),
            stored.legalHold(),
            stored.legalHoldReason(),
            stored.legalHoldSetBy(),
            stored.legalHoldSetAt(),
            stored.deletedAt(),
            stored.createdAt(),
            stored.updatedAt(),
            stored.version()));
  }
}
