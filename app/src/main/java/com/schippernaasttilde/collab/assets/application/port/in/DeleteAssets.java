package com.schippernaasttilde.collab.assets.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

@UseCase
public interface DeleteAssets {
  Either<AssetFailure, Void> delete(UUID userId, UUID assetId);
}
