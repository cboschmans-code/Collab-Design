package com.schippernaasttilde.collab.assets.application.port.in;

import io.vavr.control.Either;
import java.util.UUID;

public interface DeleteAssets {
  Either<AssetFailure, Void> delete(UUID userId, UUID assetId);
}
