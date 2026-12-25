package com.schippernaasttilde.collab.assets.application.service;

import com.schippernaasttilde.collab.assets.application.port.in.RetainAssets;
import com.schippernaasttilde.collab.assets.application.port.out.AssetQueries;
import com.schippernaasttilde.collab.assets.domain.model.AssetId;
import com.schippernaasttilde.collab.assets.domain.repository.AssetRepository;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class AssetRetentionService implements RetainAssets {

  private static final Logger LOG = LoggerFactory.getLogger(AssetRetentionService.class);
  private static final int BATCH = 1_000;

  private final AssetRepository assets;
  private final AssetQueries queries;
  private final AssetTransitions transitions;

  AssetRetentionService(
      AssetRepository assets, AssetQueries queries, AssetTransitions transitions) {
    this.assets = assets;
    this.queries = queries;
    this.transitions = transitions;
  }

  @Override
  @Transactional
  public List<String> purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces) {
    var deleted = assets.findDeletedBefore(cutoff, skipWorkspaces, BATCH);
    assets.deleteAll(deleted);
    return deleted.stream().flatMap(it -> it.allObjectKeys().stream()).toList();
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
