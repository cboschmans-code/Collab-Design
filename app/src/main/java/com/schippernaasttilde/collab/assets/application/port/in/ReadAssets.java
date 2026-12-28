package com.schippernaasttilde.collab.assets.application.port.in;

import com.schippernaasttilde.collab.assets.application.view.AssetView;
import com.schippernaasttilde.collab.assets.application.view.SignedUrl;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@UseCase
public interface ReadAssets {

  Either<AssetFailure, AssetView> get(UUID userId, UUID assetId);

  /** Leaves out what the user may not read. */
  List<AssetView> getMany(UUID userId, Collection<UUID> assetIds);

  Either<AssetFailure, SignedUrl> downloadUrl(UUID userId, UUID assetId);

  Either<AssetFailure, SignedUrl> thumbnailUrl(UUID userId, UUID assetId, int size);
}
