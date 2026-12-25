package com.schippernaasttilde.collab.assets.application.service;

import com.schippernaasttilde.collab.assets.AssetDeleted;
import com.schippernaasttilde.collab.assets.AssetUploaded;
import com.schippernaasttilde.collab.assets.OwnerType;
import com.schippernaasttilde.collab.assets.application.port.out.IntegrationEventPublisher;
import com.schippernaasttilde.collab.assets.domain.error.AssetError;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.AssetNotFound;
import com.schippernaasttilde.collab.assets.domain.model.Asset;
import com.schippernaasttilde.collab.assets.domain.model.AssetEvent;
import com.schippernaasttilde.collab.assets.domain.model.AssetId;
import com.schippernaasttilde.collab.assets.domain.model.ObjectKey;
import com.schippernaasttilde.collab.assets.domain.model.ProcessingResult;
import com.schippernaasttilde.collab.assets.domain.model.UserId;
import com.schippernaasttilde.collab.assets.domain.repository.AssetRepository;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.function.Function;
import org.springframework.stereotype.Service;

/**
 * Changes one asset, each time in its own transaction, and publishes what other modules need to
 * know. In both roles, because the worker expires uploads.
 */
@Service
public class AssetTransitions {

  private final AssetRepository assets;
  private final IntegrationEventPublisher publisher;
  private final IdGenerator ids;
  private final Clock clock;

  public AssetTransitions(
      AssetRepository assets, IntegrationEventPublisher publisher, IdGenerator ids, Clock clock) {
    this.assets = assets;
    this.publisher = publisher;
    this.ids = ids;
    this.clock = clock;
  }

  @UseCaseTransaction
  public Either<AssetError, Asset> confirmUpload(AssetId id, long actualSize, ObjectKey storedAt) {
    return change(id, it -> it.confirmUpload(actualSize, storedAt, clock.instant()));
  }

  @UseCaseTransaction
  public Either<AssetError, Asset> applyResult(AssetId id, ProcessingResult result) {
    return change(id, it -> it.applyProcessingResult(result, clock.instant()));
  }

  @UseCaseTransaction
  public Either<AssetError, Asset> failScan(AssetId id) {
    return change(id, it -> it.failScan(clock.instant()));
  }

  @UseCaseTransaction
  public Either<AssetError, Asset> expireUpload(AssetId id) {
    return change(id, it -> it.expireUpload(clock.instant()));
  }

  @UseCaseTransaction
  public Either<AssetError, Asset> delete(AssetId id, UserId actor) {
    return change(id, it -> it.delete(actor, clock.instant()));
  }

  private Either<AssetError, Asset> change(
      AssetId id, Function<Asset, Either<AssetError, Void>> transition) {
    return assets
        .findById(id)
        .<Either<AssetError, Asset>>map(Either::right)
        .orElseGet(() -> Either.left(new AssetNotFound(id)))
        .flatMap(asset ->
            transition
                .apply(asset)
                .map(ok -> {
                  assets.save(asset);
                  asset.drainEvents().forEach(this::publish);
                  return asset;
                }));
  }

  private void publish(AssetEvent event) {
    switch (event) {
      case AssetEvent.UploadConfirmed(var it) ->
          publisher.publish(
              new AssetUploaded(
                  ids.next(),
                  clock.instant(),
                  it.workspaceId(),
                  it.id(),
                  OwnerType.valueOf(it.ownerType().name()),
                  it.ownerId(),
                  it.objectKey(),
                  it.fileName(),
                  it.contentType(),
                  it.sizeBytes(),
                  it.uploadedBy()));
      case AssetEvent.AssetRemoved(var it, var actor) ->
          publisher.publish(
              new AssetDeleted(
                  ids.next(),
                  clock.instant(),
                  it.workspaceId(),
                  it.id(),
                  it.objectKey(),
                  actor.value()));
    }
  }
}
