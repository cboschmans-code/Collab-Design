package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.application.view.InvitationView;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.List;
import java.util.UUID;

@UseCase
public interface ManageInvitations {

  /** Invites nobody when one of the addresses is not valid. */
  Either<AuthFailure, Invited> invite(
      UUID actorId, UUID workspaceId, List<String> emails, WorkspaceRole role);

  Either<AuthFailure, List<InvitationView>> list(UUID actorId, UUID workspaceId);

  Either<AuthFailure, Void> revoke(UUID actorId, UUID workspaceId, UUID invitationId);

  /**
   * @param added addresses of users who are members now, or already were
   * @param invited addresses with a pending invitation
   */
  record Invited(List<String> added, List<String> invited) {}
}
