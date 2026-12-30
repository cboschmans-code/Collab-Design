package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.auth.application.view.MemberView;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.List;
import java.util.UUID;

@UseCase
public interface QueryMembers {

  /**
   * By name.
   *
   * @param query start of the name or email address, null for everyone
   * @param after the last member of the previous page, null for the first page
   */
  Either<AuthFailure, List<MemberView>> listMembers(
      UUID actorId, UUID workspaceId, String query, UUID after, int limit);
}
