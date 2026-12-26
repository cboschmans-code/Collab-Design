package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.RetainCanvas;
import com.schippernaasttilde.collab.canvas.application.port.out.DocumentRetention;
import com.schippernaasttilde.collab.canvas.application.port.out.WorkspaceMembership;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.canvas.domain.service.SnapshotRetentionPolicy;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** In both roles: the worker decides when to purge. */
@Service
class CanvasRetentionService implements RetainCanvas {

  private static final Logger LOG = LoggerFactory.getLogger(CanvasRetentionService.class);
  private static final int BATCH = 100;

  private final DocumentPurge purge;
  private final DocumentRetention documents;
  private final WorkspaceMembership workspaces;
  private final Clock clock;

  CanvasRetentionService(
      DocumentPurge purge,
      DocumentRetention documents,
      WorkspaceMembership workspaces,
      Clock clock) {
    this.purge = purge;
    this.documents = documents;
    this.workspaces = workspaces;
    this.clock = clock;
  }

  @Override
  public Map<UUID, Integer> purgeDeletedBefore(
      Instant cutoff, Set<UUID> skipWorkspaces, Consumer<List<String>> deleteObjects) {
    var purged = new HashMap<UUID, Integer>();
    List<DocumentRetention.Expired> batch;
    do {
      batch = purge.deletedBefore(cutoff, skipWorkspaces, BATCH, deleteObjects);
      batch.forEach(it -> purged.merge(it.workspaceId(), 1, Integer::sum));
    } while (batch.size() == BATCH);
    int comments;
    do {
      comments = purge.comments(cutoff, skipWorkspaces, BATCH);
    } while (comments == BATCH);
    return purged;
  }

  @Override
  public int purgeWorkspace(UUID workspaceId, Consumer<List<String>> deleteObjects) {
    var total = 0;
    int purged;
    do {
      purged = purge.ofWorkspace(workspaceId, BATCH, deleteObjects).size();
      total += purged;
    } while (purged == BATCH);
    documents.purgeSettings(workspaceId);
    return total;
  }

  @Override
  public int thinSnapshots() {
    var now = clock.instant();
    var held = new HashMap<UUID, Boolean>();
    var deleted = 0;
    UUID last = new UUID(0, 0);
    List<DocumentRetention.Thinnable> batch;
    do {
      batch = documents.withOldSnapshots(SnapshotRetentionPolicy.neverBefore(now), last, BATCH);
      for (var it : batch) {
        last = it.documentId();
        if (!held.computeIfAbsent(
            it.workspaceId(), id -> workspaces.isUnderLegalHold(new WorkspaceId(id)))) {
          deleted += thin(it, now);
        }
      }
    } while (batch.size() == BATCH);
    return deleted;
  }

  private int thin(DocumentRetention.Thinnable it, Instant now) {
    try {
      var expendable =
          SnapshotRetentionPolicy.expendable(
              documents.automaticSnapshots(it.documentId()), it.latestVersion(), now);
      return expendable.isEmpty() ? 0 : documents.deleteSnapshots(it.documentId(), expendable);
    } catch (RuntimeException e) {
      LOG.error("Could not thin the snapshots of document {}", it.documentId(), e);
      return 0; // the others still count
    }
  }
}
