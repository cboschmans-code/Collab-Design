package com.schippernaasttilde.collab.assets.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

/** For the uploader and for admins of the workspace. */
@UseCase
public interface DeleteAssetUseCase {

  Either<AssetFailure, Void> handle(DeleteAsset command);

  record DeleteAsset(UUID userId, UUID assetId) {}
}
