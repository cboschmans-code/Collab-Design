package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.auth.application.view.InvitationView;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.List;
import java.util.UUID;

@UseCase
public interface QueryInvitations {

  /** Those that are still open. */
  Either<AuthFailure, List<InvitationView>> list(UUID actorId, UUID workspaceId);
}
