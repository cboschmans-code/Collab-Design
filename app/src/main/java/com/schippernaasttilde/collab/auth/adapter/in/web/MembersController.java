package com.schippernaasttilde.collab.auth.adapter.in.web;

import com.schippernaasttilde.collab.auth.application.port.in.ManageMembers;
import com.schippernaasttilde.collab.auth.application.view.MemberView;
import com.schippernaasttilde.collab.shared.security.CurrentUser;
import com.schippernaasttilde.contracts.auth.api.MembersApi;
import com.schippernaasttilde.contracts.auth.model.Member;
import com.schippernaasttilde.contracts.auth.model.MemberList;
import com.schippernaasttilde.contracts.auth.model.RoleChange;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("app")
class MembersController implements MembersApi {

  private final ManageMembers members;

  MembersController(ManageMembers members) {
    this.members = members;
  }

  @Override
  public ResponseEntity<MemberList> listMembers(
      UUID id, String query, String cursor, Integer limit) {
    var rows =
        members
            .listMembers(CurrentUser.get().id(), id, query, ApiModels.cursor(cursor), limit + 1)
            .getOrElseThrow(AuthProblems::exception);
    return ResponseEntity.ok(
        new MemberList(ApiModels.page(rows, limit, MembersController::member))
            .nextCursor(ApiModels.nextCursor(rows, limit, it -> it.user().id())));
  }

  @Override
  public ResponseEntity<Void> changeMemberRole(UUID id, UUID userId, RoleChange change) {
    members
        .changeRole(CurrentUser.get().id(), id, userId, ApiModels.role(change.getRole()))
        .getOrElseThrow(AuthProblems::exception);
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<Void> removeMember(UUID id, UUID userId) {
    members.remove(CurrentUser.get().id(), id, userId).getOrElseThrow(AuthProblems::exception);
    return ResponseEntity.noContent().build();
  }

  private static Member member(MemberView it) {
    return new Member(ApiModels.user(it.user()), ApiModels.role(it.role()), it.joinedAt());
  }
}
