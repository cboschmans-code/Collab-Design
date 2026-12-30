package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.auth.UserSummary;
import com.schippernaasttilde.collab.auth.application.view.WorkspaceView;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@UseCase
public interface QueryUsers {

  Either<AuthFailure, Me> me(UUID userId);

  /** Leaves out users who share no workspace with the caller. */
  List<UserSummary> findUsers(UUID callerId, Collection<UUID> ids);

  record Me(UserSummary user, List<WorkspaceView> workspaces) {}
}
