package com.schippernaasttilde.collab.auth.adapter.in.web;

import com.schippernaasttilde.collab.auth.application.port.in.ManageInvitations;
import com.schippernaasttilde.collab.auth.application.view.InvitationView;
import com.schippernaasttilde.collab.shared.security.CurrentUser;
import com.schippernaasttilde.contracts.auth.api.InvitationsApi;
import com.schippernaasttilde.contracts.auth.model.InvitationList;
import com.schippernaasttilde.contracts.auth.model.InvitationResult;
import com.schippernaasttilde.contracts.auth.model.NewInvitations;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("app")
class InvitationsController implements InvitationsApi {

  private final ManageInvitations invitations;

  InvitationsController(ManageInvitations invitations) {
    this.invitations = invitations;
  }

  @Override
  public ResponseEntity<InvitationResult> inviteMembers(UUID id, NewInvitations request) {
    var result =
        invitations
            .invite(
                CurrentUser.get().id(), id, request.getEmails(), ApiModels.role(request.getRole()))
            .getOrElseThrow(AuthProblems::exception);
    return ResponseEntity.ok(new InvitationResult(result.added(), result.invited()));
  }

  @Override
  public ResponseEntity<InvitationList> listInvitations(UUID id) {
    var pending =
        invitations.list(CurrentUser.get().id(), id).getOrElseThrow(AuthProblems::exception);
    return ResponseEntity.ok(
        new InvitationList(pending.stream().map(InvitationsController::invitation).toList()));
  }

  @Override
  public ResponseEntity<Void> revokeInvitation(UUID id, UUID invitationId) {
    invitations
        .revoke(CurrentUser.get().id(), id, invitationId)
        .getOrElseThrow(AuthProblems::exception);
    return ResponseEntity.noContent().build();
  }

  private static com.schippernaasttilde.contracts.auth.model.Invitation invitation(
      InvitationView it) {
    return new com.schippernaasttilde.contracts.auth.model.Invitation(
        it.id(), it.email(), ApiModels.role(it.role()), it.invitedBy(), it.expiresAt());
  }
}
