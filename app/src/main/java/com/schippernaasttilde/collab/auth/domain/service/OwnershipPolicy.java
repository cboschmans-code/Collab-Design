package com.schippernaasttilde.collab.auth.domain.service;

import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.WorkspaceError.LastOwner;
import com.schippernaasttilde.collab.auth.domain.model.Role;
import io.vavr.control.Either;

/** A workspace always keeps an owner. */
public final class OwnershipPolicy {

  private OwnershipPolicy() {}

  /** Whether a member with this role may lose it, given how many owners there are now. */
  public static Either<AuthError, Void> mayLose(Role role, long owners) {
    return role == Role.OWNER && owners <= 1 ? Either.left(new LastOwner()) : Either.right(null);
  }
}
