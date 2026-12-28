package com.schippernaasttilde.collab.assets.application.service;

import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure;
import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure.AssetNotFound;
import com.schippernaasttilde.collab.assets.application.port.in.RecordProcessing;
import com.schippernaasttilde.collab.assets.application.port.out.AssetMetrics;
import com.schippernaasttilde.collab.assets.application.port.out.AssetQueries;
import com.schippernaasttilde.collab.assets.domain.model.AssetId;
import com.schippernaasttilde.collab.assets.domain.model.ProcessingResult;
import com.schippernaasttilde.collab.assets.domain.model.ScanStatus;
import com.schippernaasttilde.collab.assets.domain.model.Status;
import com.schippernaasttilde.collab.assets.domain.model.UploadPolicy;
import com.schippernaasttilde.collab.assets.domain.repository.AssetRepository;
import io.vavr.control.Either;
import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RecordProcessingHandler implements RecordProcessing {

  private static final Logger LOG = LoggerFactory.getLogger(RecordProcessingHandler.class);
  private static final int BATCH = 500;

  private final AssetRepository assets;
  private final AssetQueries queries;
  private final AssetTransitions transitions;
  private final AssetMetrics metrics;
  private final UploadPolicy policy;
  private final Clock clock;

  public RecordProcessingHandler(
      AssetRepository assets,
      AssetQueries queries,
      AssetTransitions transitions,
      AssetMetrics metrics,
      UploadPolicy policy,
      Clock clock) {
    this.assets = assets;
    this.queries = queries;
    this.transitions = transitions;
    this.metrics = metrics;
    this.policy = policy;
    this.clock = clock;
  }

  @Override
  public Either<AssetFailure, Void> applyResult(Processed command) {
    var id = new AssetId(command.assetId());
    var before = assets.findById(id);
    if (before.isEmpty()) {
      return Either.left(new AssetNotFound());
    }
    if (before.get().status() != Status.SCANNING) {
      return Either.right(null);
    }
    var result =
        new ProcessingResult(
            ScanStatus.valueOf(command.scanStatus()),
            command.thumbnailKeys(),
            command.width(),
            command.height(),
            command.sha256(),
            command.detectedContentType());
    var uploaded = before.get().state().updatedAt();
    return transitions
        .applyResult(id, result)
        .peek(it ->
            metrics.scanned(command.scanStatus(), Duration.between(uploaded, clock.instant())))
        .<Void>map(it -> null)
        .mapLeft(AssetFailures::of);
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
