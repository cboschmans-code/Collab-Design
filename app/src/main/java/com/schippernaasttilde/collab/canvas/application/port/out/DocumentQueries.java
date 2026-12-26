package com.schippernaasttilde.collab.canvas.application.port.out;

import com.schippernaasttilde.collab.canvas.SnapshotData;
import com.schippernaasttilde.collab.canvas.application.view.DocumentSummaryView;
import com.schippernaasttilde.collab.canvas.application.view.StateView;
import com.schippernaasttilde.collab.canvas.application.view.VersionView;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceRole;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

public interface DocumentQueries {

  /**
   * What decides which documents someone can open.
   *
   * @param role never null
   */
  record Reader(UUID userId, UUID workspaceId, WorkspaceRole role, Set<UUID> joinedChannels) {}

  record Filter(String title, boolean owned, Instant beforeEditedAt, UUID beforeId, int limit) {}

  Set<UUID> readableIds(Reader reader);

  List<DocumentSummaryView> readable(Reader reader, Filter filter);

  /** Newest first. */
  List<VersionView> versions(UUID documentId, Long before, int limit);

  /** Documents of the workspace that are shared with this user in person, in order of id. */
  List<UUID> sharedWith(UUID userId, UUID workspaceId);

  /** The content of a stored state, read piece by piece. */
  Optional<StateView> state(UUID documentId, long version);

  Optional<SnapshotData> snapshot(UUID documentId, long version);
}
