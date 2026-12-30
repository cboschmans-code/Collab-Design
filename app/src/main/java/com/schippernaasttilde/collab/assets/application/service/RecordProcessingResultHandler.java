package com.schippernaasttilde.collab.assets.application.service;

import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure;
import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure.AssetNotFound;
import com.schippernaasttilde.collab.assets.application.port.in.RecordProcessingResultUseCase;
import com.schippernaasttilde.collab.assets.application.port.out.AssetMetrics;
import com.schippernaasttilde.collab.assets.domain.model.AssetId;
import com.schippernaasttilde.collab.assets.domain.model.ProcessingResult;
import com.schippernaasttilde.collab.assets.domain.model.ScanStatus;
import com.schippernaasttilde.collab.assets.domain.model.Status;
import com.schippernaasttilde.collab.assets.domain.repository.AssetRepository;
import io.vavr.control.Either;
import java.time.Clock;
import java.time.Duration;

public class RecordProcessingResultHandler implements RecordProcessingResultUseCase {

  private final AssetRepository assets;
  private final AssetTransitions transitions;
  private final AssetMetrics metrics;
  private final Clock clock;

  public RecordProcessingResultHandler(
      AssetRepository assets, AssetTransitions transitions, AssetMetrics metrics, Clock clock) {
    this.assets = assets;
    this.transitions = transitions;
    this.metrics = metrics;
    this.clock = clock;
  }

  @Override
  public Either<AssetFailure, Void> handle(RecordProcessingResult command) {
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
}
