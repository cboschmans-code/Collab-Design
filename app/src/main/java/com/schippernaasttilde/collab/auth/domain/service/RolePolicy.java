package com.schippernaasttilde.collab.auth.domain.service;

import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.NotPermitted;
import com.schippernaasttilde.collab.auth.domain.model.Role;
import io.vavr.control.Either;

/** Who may do what: the roles table in the shared contracts doc. */
public final class RolePolicy {

  private RolePolicy() {}

  /** Renaming, inviting, seeing invitations and the audit log. */
  public static Either<AuthError, Void> mayManage(Role actor) {
    return permit(actor == Role.OWNER || actor == Role.ADMIN);
  }

  /** Deleting the workspace, and the legal hold. */
  public static Either<AuthError, Void> mayActAsOwner(Role actor) {
    return permit(actor == Role.OWNER);
  }

  /** Giving someone this role, or taking it away. Only owners decide about owners. */
  public static Either<AuthError, Void> mayGrantOrRemove(Role actor, Role role) {
    return mayManage(actor).flatMap(ok -> permit(actor == Role.OWNER || role != Role.OWNER));
  }

  private static Either<AuthError, Void> permit(boolean allowed) {
    return allowed ? Either.right(null) : Either.left(new NotPermitted());
  }
}
