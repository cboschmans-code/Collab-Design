package com.schippernaasttilde.collab.auth.application.port.out;

import com.schippernaasttilde.collab.auth.application.view.InvitationView;
import com.schippernaasttilde.collab.auth.application.view.WorkspaceView;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkspaceQueries {

  /** By name, without deleted ones. */
  List<WorkspaceView> workspacesOf(UUID userId);

  /** Also for a deleted workspace. */
  boolean isUnderLegalHold(UUID workspaceId);

  /** Empty for a deleted workspace. */
  Optional<String> slugOf(UUID workspaceId);

  List<InvitationView> pendingInvitations(UUID workspaceId, Instant now);
}
