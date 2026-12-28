package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@UseCase
public interface PurgeMessages {

  Map<UUID, Integer> purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces);

  int purgeWorkspace(UUID workspaceId);
}
