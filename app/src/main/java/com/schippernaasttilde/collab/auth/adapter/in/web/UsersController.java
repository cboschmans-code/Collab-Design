package com.schippernaasttilde.collab.auth.adapter.in.web;

import static com.schippernaasttilde.collab.auth.adapter.in.web.AuthProblems.valid;

import com.schippernaasttilde.collab.auth.application.port.in.QueryUsers;
import com.schippernaasttilde.collab.auth.application.port.in.UpdateProfileUseCase;
import com.schippernaasttilde.collab.auth.application.port.in.UpdateProfileUseCase.UpdateProfile;
import com.schippernaasttilde.collab.shared.security.CurrentUser;
import com.schippernaasttilde.contracts.auth.api.UsersApi;
import com.schippernaasttilde.contracts.auth.model.Me;
import com.schippernaasttilde.contracts.auth.model.ProfileChange;
import com.schippernaasttilde.contracts.auth.model.UserList;
import java.util.List;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("app")
class UsersController implements UsersApi {

  private final UpdateProfileUseCase updateProfile;
  private final QueryUsers users;

  UsersController(UpdateProfileUseCase updateProfile, QueryUsers users) {
    this.updateProfile = updateProfile;
    this.users = users;
  }

  @Override
  public ResponseEntity<Me> getMe() {
    var me = users.me(CurrentUser.get().id()).getOrElseThrow(AuthProblems::exception);
    return ResponseEntity.ok(
        new Me(
            ApiModels.signedInUser(me.user()),
            me.workspaces().stream().map(ApiModels::workspace).toList()));
  }

  @Override
  public ResponseEntity<Void> updateMe(ProfileChange change) {
    valid(
            UpdateProfile.validateThenCreate(
                CurrentUser.get().id(),
                change.getDisplayName(),
                change.getAvatarAssetId(),
                change.getTimezone()))
        .flatMap(updateProfile::handle)
        .getOrElseThrow(AuthProblems::exception);
    return ResponseEntity.noContent().build();
  }

  @Override
  public ResponseEntity<UserList> findUsers(List<UUID> ids) {
    return ResponseEntity.ok(
        new UserList(
            users.findUsers(CurrentUser.get().id(), ids).stream().map(ApiModels::user).toList()));
  }
}
