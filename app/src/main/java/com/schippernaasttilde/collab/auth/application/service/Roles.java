package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.domain.model.Role;

/** Between the domain's role and the one in the module API. */
final class Roles {

  private Roles() {}

  static WorkspaceRole toApi(Role role) {
    return WorkspaceRole.valueOf(role.name());
  }

  static Role toDomain(WorkspaceRole role) {
    return Role.valueOf(role.name());
  }
}
