package com.schippernaasttilde.collab.assets.application.port.in;

import com.schippernaasttilde.collab.assets.domain.error.AssetError;
import io.vavr.control.Either;
import java.util.UUID;

public interface DeleteAssets {
  Either<AssetError, Void> delete(UUID userId, UUID assetId);
}
