package com.schippernaasttilde.collab.assets.application.service;

import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure;
import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure.NotPermitted;
import com.schippernaasttilde.collab.assets.application.port.in.RequestUploadUseCase;
import com.schippernaasttilde.collab.assets.application.port.out.AssetMetrics;
import com.schippernaasttilde.collab.assets.application.port.out.AssetQueries;
import com.schippernaasttilde.collab.assets.application.port.out.ObjectStore;
import com.schippernaasttilde.collab.assets.application.port.out.OwnerAccess;
import com.schippernaasttilde.collab.assets.application.port.out.WorkspaceMembership;
import com.schippernaasttilde.collab.assets.domain.error.AssetError;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.InvalidUpload;
import com.schippernaasttilde.collab.assets.domain.factory.AssetFactory;
import com.schippernaasttilde.collab.assets.domain.model.Asset;
import com.schippernaasttilde.collab.assets.domain.model.UserId;
import com.schippernaasttilde.collab.assets.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.assets.domain.repository.AssetRepository;
import com.schippernaasttilde.collab.assets.domain.service.QuotaPolicy;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import java.util.Map;

public class RequestUploadHandler implements RequestUploadUseCase {

  private final AssetRepository assets;
  private final AssetQueries queries;
  private final ObjectStore store;
  private final OwnerAccess access;
  private final WorkspaceMembership membership;
  private final AssetMetrics metrics;
  private final QuotaPolicy quota;
  private final AssetFactory factory;

  public RequestUploadHandler(
      AssetRepository assets,
      AssetQueries queries,
      ObjectStore store,
      OwnerAccess access,
      WorkspaceMembership membership,
      AssetMetrics metrics,
      QuotaPolicy quota,
      AssetFactory factory) {
    this.assets = assets;
    this.queries = queries;
    this.store = store;
    this.access = access;
    this.membership = membership;
    this.metrics = metrics;
    this.quota = quota;
    this.factory = factory;
  }

  /** Uploads at the same moment can together go over the quota by their own size. */
  @Override
  @UseCaseTransaction
  public Either<AssetFailure, UploadTicket> handle(RequestUpload command) {
    var owner = AssetViews.owner(command.ownerType(), command.ownerId());
    if (!membership.isMember(command.userId(), command.workspaceId())
        || !access.canUpload(command.userId(), command.ownerType(), command.ownerId())) {
      return Either.left(new NotPermitted());
    }
    return factory
        .create(
            new WorkspaceId(command.workspaceId()),
            owner,
            new UserId(command.userId()),
            command.fileName(),
            command.contentType(),
            command.sizeBytes())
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
}
