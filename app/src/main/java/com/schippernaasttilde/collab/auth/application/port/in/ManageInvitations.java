package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.application.view.InvitationView;
import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import io.vavr.control.Either;
import java.util.List;
import java.util.UUID;

public interface ManageInvitations {

  /** Invites nobody when one of the addresses is not valid. */
  Either<AuthError, Invited> invite(
      UUID actorId, UUID workspaceId, List<String> emails, WorkspaceRole role);

  Either<AuthError, List<InvitationView>> list(UUID actorId, UUID workspaceId);

  Either<AuthError, Void> revoke(UUID actorId, UUID workspaceId, UUID invitationId);

  /**
   * @param added addresses of users who are members now, or already were
   * @param invited addresses with a pending invitation
   */
  record Invited(List<String> added, List<String> invited) {}
}
