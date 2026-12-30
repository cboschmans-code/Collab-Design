package com.schippernaasttilde.collab.assets.application.service;

import com.schippernaasttilde.collab.assets.application.port.in.CleanUpScans;
import com.schippernaasttilde.collab.assets.application.port.out.AssetQueries;
import com.schippernaasttilde.collab.assets.domain.model.AssetId;
import com.schippernaasttilde.collab.assets.domain.model.UploadPolicy;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CleanUpScansHandler implements CleanUpScans {

  private static final Logger LOG = LoggerFactory.getLogger(CleanUpScansHandler.class);
  private static final int BATCH = 500;

  private final AssetQueries queries;
  private final AssetTransitions transitions;
  private final UploadPolicy policy;
  private final Clock clock;

  public CleanUpScansHandler(
      AssetQueries queries, AssetTransitions transitions, UploadPolicy policy, Clock clock) {
    this.queries = queries;
    this.transitions = transitions;
    this.policy = policy;
    this.clock = clock;
  }

  @Override
  public void failStuckScans() {
    var before = clock.instant().minus(policy.scanTimeout());
    for (var id : queries.scanningSince(before, BATCH)) {
      try {
        transitions
            .failScan(new AssetId(id))
            .peek(it -> LOG.warn("No scan result for asset {} in time", id));
      } catch (RuntimeException e) {
        LOG.error("Could not give up on the scan of asset {}", id, e); // the others still count
      }
    }
  }
}
