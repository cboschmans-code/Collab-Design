package com.schippernaasttilde.collab.assets.application.service;

import com.schippernaasttilde.collab.assets.OwnerType;
import com.schippernaasttilde.collab.assets.StoredFile;
import com.schippernaasttilde.collab.assets.application.port.in.LocateFiles;
import com.schippernaasttilde.collab.assets.application.port.out.OwnerAccess;
import com.schippernaasttilde.collab.assets.domain.model.Asset;
import com.schippernaasttilde.collab.assets.domain.model.Owner;
import com.schippernaasttilde.collab.assets.domain.repository.AssetRepository;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import org.springframework.stereotype.Service;

/** In both roles: the worker needs the pictures in a canvas. */
@Service
class FileLocationService implements LocateFiles {

  private static final int LARGEST_THUMBNAIL = 1024;

  private final AssetRepository assets;
  private final OwnerAccess access;

  FileLocationService(AssetRepository assets, OwnerAccess access) {
    this.assets = assets;
    this.access = access;
  }

  @Override
  public List<StoredFile> ownedBy(OwnerType ownerType, UUID ownerId, Collection<UUID> assetIds) {
    return find(assetIds, AssetViews.owner(ownerType, ownerId)::equals);
  }

  @Override
  public List<StoredFile> readableBy(UUID userId, Collection<UUID> assetIds) {
    var known = new HashMap<Owner, Boolean>();
    return find(
        assetIds,
        owner -> known.computeIfAbsent(owner, it -> AssetViews.canRead(access, userId, it)));
  }

  private List<StoredFile> find(Collection<UUID> assetIds, Predicate<Owner> accepts) {
    return assets.findAll(assetIds).stream()
        .filter(Asset::isDownloadable)
        .filter(it -> accepts.test(it.owner()))
        .map(FileLocationService::location)
        .toList();
  }

  private static StoredFile location(Asset asset) {
    var state = asset.state();
    return new StoredFile(
        state.id(),
        state.objectKey(),
        state.contentType(),
        state.sizeBytes(),
        asset.thumbnail(LARGEST_THUMBNAIL).getOrNull());
  }
}
