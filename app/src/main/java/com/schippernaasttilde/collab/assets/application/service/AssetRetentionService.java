package com.schippernaasttilde.collab.assets.application.service;

import com.schippernaasttilde.collab.assets.application.port.in.RetainAssets;
import com.schippernaasttilde.collab.assets.application.port.out.AssetQueries;
import com.schippernaasttilde.collab.assets.domain.model.Asset;
import com.schippernaasttilde.collab.assets.domain.model.AssetId;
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

@Service
class AssetRetentionService implements RetainAssets {

  private static final Logger LOG = LoggerFactory.getLogger(AssetRetentionService.class);
  private static final int BATCH = 1_000;

  private final AssetPurge purge;
  private final AssetQueries queries;
  private final AssetTransitions transitions;

  AssetRetentionService(AssetPurge purge, AssetQueries queries, AssetTransitions transitions) {
    this.purge = purge;
    this.queries = queries;
    this.transitions = transitions;
  }

  @Override
  public Map<UUID, Integer> purgeDeletedBefore(
      Instant cutoff, Set<UUID> skipWorkspaces, Consumer<List<String>> deleteObjects) {
    var purged = new HashMap<UUID, Integer>();
    List<Asset> batch;
    do {
      batch = purge.deletedBefore(cutoff, skipWorkspaces, BATCH, deleteObjects);
      batch.forEach(it -> purged.merge(it.workspaceId().value(), 1, Integer::sum));
    } while (batch.size() == BATCH);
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
    return total;
  }

  /** At most one batch. The next run does the rest. */
  @Override
  public int expireStaleUploads(Instant cutoff) {
    var expired = 0;
    for (var id : queries.pendingSince(cutoff, BATCH)) {
      try {
        if (transitions.expireUpload(new AssetId(id)).isRight()) {
          expired++;
        }
      } catch (RuntimeException e) {
        LOG.error("Could not expire the upload of asset {}", id, e); // the others still count
      }
    }
    return expired;
  }
}
