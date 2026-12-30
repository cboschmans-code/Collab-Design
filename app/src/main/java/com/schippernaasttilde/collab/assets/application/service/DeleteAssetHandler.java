package com.schippernaasttilde.collab.assets.application.service;

import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure;
import com.schippernaasttilde.collab.assets.application.port.in.DeleteAssetUseCase;
import com.schippernaasttilde.collab.assets.application.port.out.OwnerAccess;
import com.schippernaasttilde.collab.assets.application.port.out.WorkspaceMembership;
import com.schippernaasttilde.collab.assets.domain.error.AssetError;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.AssetNotFound;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.NotPermitted;
import com.schippernaasttilde.collab.assets.domain.model.Asset;
import com.schippernaasttilde.collab.assets.domain.model.AssetId;
import com.schippernaasttilde.collab.assets.domain.model.UserId;
import com.schippernaasttilde.collab.assets.domain.repository.AssetRepository;
import io.vavr.control.Either;
import java.util.UUID;

public class DeleteAssetHandler implements DeleteAssetUseCase {

  private final AssetRepository assets;
  private final AssetTransitions transitions;
  private final OwnerAccess access;
  private final WorkspaceMembership membership;

  public DeleteAssetHandler(
      AssetRepository assets,
      AssetTransitions transitions,
      OwnerAccess access,
      WorkspaceMembership membership) {
    this.assets = assets;
    this.transitions = transitions;
    this.access = access;
    this.membership = membership;
  }

  @Override
  public Either<AssetFailure, Void> handle(DeleteAsset command) {
    var id = new AssetId(command.assetId());
    return assets
        .findById(id)
        .<Either<AssetError, Asset>>map(Either::right)
        .orElseGet(() -> Either.left(new AssetNotFound(id)))
        .flatMap(asset -> permit(command.userId(), asset))
        .flatMap(asset -> transitions.delete(id, new UserId(command.userId())))
        .<Void>map(asset -> null)
        .mapLeft(AssetFailures::of);
  }

  private Either<AssetError, Asset> permit(UUID userId, Asset asset) {
    var workspaceId = asset.workspaceId().value();
    var isUploader =
        asset.uploadedBy().value().equals(userId) && membership.isMember(userId, workspaceId);
    if (isUploader || membership.isAdmin(userId, workspaceId)) {
      return Either.right(asset);
    }
    return Either.left(
        AssetViews.canRead(access, userId, asset.owner())
            ? new NotPermitted()
            : new AssetNotFound(asset.id()));
  }
}
