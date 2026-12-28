package com.schippernaasttilde.collab.assets.application.service;

import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure;
import com.schippernaasttilde.collab.assets.application.port.in.ReadAssets;
import com.schippernaasttilde.collab.assets.application.port.out.ObjectStore;
import com.schippernaasttilde.collab.assets.application.port.out.OwnerAccess;
import com.schippernaasttilde.collab.assets.application.view.AssetView;
import com.schippernaasttilde.collab.assets.application.view.SignedUrl;
import com.schippernaasttilde.collab.assets.domain.error.AssetError;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.AssetNotFound;
import com.schippernaasttilde.collab.assets.domain.model.Asset;
import com.schippernaasttilde.collab.assets.domain.model.AssetId;
import com.schippernaasttilde.collab.assets.domain.model.Owner;
import com.schippernaasttilde.collab.assets.domain.repository.AssetRepository;
import com.schippernaasttilde.collab.assets.domain.service.ContentDispositionFormatter;
import io.vavr.control.Either;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;

public class ReadAssetsHandler implements ReadAssets {

  private final AssetRepository assets;
  private final OwnerAccess access;
  private final ObjectStore store;

  public ReadAssetsHandler(AssetRepository assets, OwnerAccess access, ObjectStore store) {
    this.assets = assets;
    this.access = access;
    this.store = store;
  }

  @Override
  public Either<AssetFailure, AssetView> get(UUID userId, UUID assetId) {
    return readable(userId, assetId).map(AssetViews::view).mapLeft(AssetFailures::of);
  }

  @Override
  public List<AssetView> getMany(UUID userId, Collection<UUID> assetIds) {
    var allowed = new HashMap<Owner, Boolean>();
    return assets.findAll(assetIds).stream()
        .filter(it ->
            allowed.computeIfAbsent(it.owner(), owner -> AssetViews.canRead(access, userId, owner)))
        .map(AssetViews::view)
        .toList();
  }

  @Override
  public Either<AssetFailure, SignedUrl> downloadUrl(UUID userId, UUID assetId) {
    return readable(userId, assetId)
        .flatMap(asset -> asset.requireDownloadable().map(ok -> asset.state()))
        .map(it ->
            store.presignDownload(
                it.objectKey(),
                it.contentType(),
                ContentDispositionFormatter.attachment(it.fileName())))
        .mapLeft(AssetFailures::of);
  }

  @Override
  public Either<AssetFailure, SignedUrl> thumbnailUrl(UUID userId, UUID assetId, int size) {
    return readable(userId, assetId)
        .flatMap(asset -> asset.thumbnail(size))
        .map(store::presignThumbnail)
        .mapLeft(AssetFailures::of);
  }

  private Either<AssetError, Asset> readable(UUID userId, UUID assetId) {
    var id = new AssetId(assetId);
    return assets
        .findById(id)
        .filter(it -> AssetViews.canRead(access, userId, it.owner()))
        .<Either<AssetError, Asset>>map(Either::right)
        .orElseGet(() -> Either.left(new AssetNotFound(id)));
  }
}
