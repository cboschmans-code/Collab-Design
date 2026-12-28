package com.schippernaasttilde.collab.assets.application.service;

import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure;
import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure.AssetNotFound;
import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure.NotPermitted;
import com.schippernaasttilde.collab.assets.application.port.in.UploadAssets;
import com.schippernaasttilde.collab.assets.application.port.out.AssetMetrics;
import com.schippernaasttilde.collab.assets.application.port.out.AssetQueries;
import com.schippernaasttilde.collab.assets.application.port.out.ObjectStore;
import com.schippernaasttilde.collab.assets.application.port.out.OwnerAccess;
import com.schippernaasttilde.collab.assets.application.port.out.WorkspaceMembership;
import com.schippernaasttilde.collab.assets.application.view.AssetView;
import com.schippernaasttilde.collab.assets.domain.error.AssetError;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.InvalidUpload;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.UploadIncomplete;
import com.schippernaasttilde.collab.assets.domain.model.Asset;
import com.schippernaasttilde.collab.assets.domain.model.AssetId;
import com.schippernaasttilde.collab.assets.domain.model.ObjectKey;
import com.schippernaasttilde.collab.assets.domain.model.UserId;
import com.schippernaasttilde.collab.assets.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.assets.domain.repository.AssetRepository;
import com.schippernaasttilde.collab.assets.domain.service.QuotaPolicy;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.time.Clock;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class UploadAssetsHandler implements UploadAssets {

  private static final Logger LOG = LoggerFactory.getLogger(UploadAssetsHandler.class);

  private final AssetRepository assets;
  private final AssetQueries queries;
  private final AssetTransitions transitions;
  private final ObjectStore store;
  private final OwnerAccess access;
  private final WorkspaceMembership membership;
  private final AssetMetrics metrics;
  private final QuotaPolicy quota;
  private final UploadPolicy policy;
  private final IdGenerator ids;
  private final Clock clock;

  public UploadAssetsHandler(
      AssetRepository assets,
      AssetQueries queries,
      AssetTransitions transitions,
      ObjectStore store,
      OwnerAccess access,
      WorkspaceMembership membership,
      AssetMetrics metrics,
      QuotaPolicy quota,
      UploadPolicy policy,
      IdGenerator ids,
      Clock clock) {
    this.assets = assets;
    this.queries = queries;
    this.transitions = transitions;
    this.store = store;
    this.access = access;
    this.membership = membership;
    this.metrics = metrics;
    this.quota = quota;
    this.policy = policy;
    this.ids = ids;
    this.clock = clock;
  }

  /** Uploads at the same moment can together go over the quota by their own size. */
  @Override
  @UseCaseTransaction
  public Either<AssetFailure, UploadTicket> requestUpload(RequestUpload command) {
    var owner = AssetViews.owner(command.ownerType(), command.ownerId());
    if (!membership.isMember(command.userId(), command.workspaceId())
        || !access.canUpload(command.userId(), command.ownerType(), command.ownerId())) {
      return Either.left(new NotPermitted());
    }
    return Asset.validateThenCreate(
            new AssetId(ids.next()),
            new WorkspaceId(command.workspaceId()),
            owner,
            new UserId(command.userId()),
            command.fileName(),
            command.contentType(),
            command.sizeBytes(),
            policy.maxSizeBytes(),
            clock.instant())
        .toEither()
        .<AssetError>mapLeft(errors -> new InvalidUpload(errors.toJavaList()))
        .flatMap(asset -> withinQuota(asset))
        .map(asset -> {
          assets.save(asset);
          return ticket(asset);
        })
        .mapLeft(AssetFailures::of);
  }

  private Either<AssetError, Asset> withinQuota(Asset asset) {
    var state = asset.state();
    return quota
        .mayAdd(queries.usedBytes(state.workspaceId()), state.sizeBytes())
        .map(ok -> asset)
        .peekLeft(error -> metrics.uploadRefused("quota_exceeded"));
  }

  private UploadTicket ticket(Asset asset) {
    var state = asset.state();
    var url = store.presignUpload(state.objectKey(), state.contentType(), state.sizeBytes());
    return new UploadTicket(state.id(), url, Map.of("Content-Type", state.contentType()));
  }

  /** Not in a transaction: slow storage would hold on to database connections. */
  @Override
  public Either<AssetFailure, AssetView> confirmUpload(UUID userId, UUID assetId) {
    var id = new AssetId(assetId);
    var found = assets.findById(id).filter(it -> it.uploadedBy().value().equals(userId));
    if (found.isEmpty()) {
      return Either.left(new AssetNotFound());
    }
    var asset = found.get();
    return switch (asset.status()) {
      case PENDING_UPLOAD -> store(asset).map(AssetViews::view).mapLeft(AssetFailures::of);
      case SCANNING, READY, QUARANTINED, FAILED -> Either.right(AssetViews.view(asset));
      case DELETED -> Either.left(new AssetNotFound());
    };
  }

  private Either<AssetError, Asset> store(Asset asset) {
    var upload = asset.objectKey();
    var copy = ObjectKey.stored(asset.workspaceId(), asset.id(), ids.next());
    var copied = false;
    var confirmed = false;
    try {
      copied = store.copy(upload.value(), copy.value());
      var size = copied ? store.size(copy.value()) : OptionalLong.empty();
      var result =
          size.isEmpty()
              ? Either.<AssetError, Asset>left(new UploadIncomplete(asset.id()))
              : transitions.confirmUpload(asset.id(), size.getAsLong(), copy);
      confirmed = result.isRight();
      result
          .peek(it -> metrics.uploadCompleted(it.state().sizeBytes()))
          .peekLeft(it -> metrics.uploadRefused("incomplete"));
      return result;
    } finally {
      if (confirmed) {
        deleteQuietly(upload);
      } else if (copied) {
        deleteQuietly(copy);
      }
    }
  }

  /** What stays behind is removed when the asset is purged. */
  private void deleteQuietly(ObjectKey key) {
    try {
      store.delete(key.value());
    } catch (RuntimeException e) {
      LOG.warn("Could not delete {} from storage", key.value(), e);
    }
  }
}
