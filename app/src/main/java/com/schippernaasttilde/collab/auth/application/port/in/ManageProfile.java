package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.auth.UserSummary;
import com.schippernaasttilde.collab.auth.application.view.WorkspaceView;
import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import io.vavr.control.Either;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ManageProfile {

  Either<AuthError, Me> me(UUID userId);

  /** What is null stays as it is. */
  Either<AuthError, Void> updateProfile(UpdateProfile command);

  /** Leaves out users who share no workspace with the caller. */
  List<UserSummary> findUsers(UUID callerId, Collection<UUID> ids);

  record Me(UserSummary user, List<WorkspaceView> workspaces) {}

  record UpdateProfile(UUID userId, String displayName, UUID avatarAssetId, String timezone) {}
}
