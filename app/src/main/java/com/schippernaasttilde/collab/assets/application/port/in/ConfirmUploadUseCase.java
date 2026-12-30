package com.schippernaasttilde.collab.assets.application.port.in;

import com.schippernaasttilde.collab.assets.application.view.AssetView;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

/** For the uploader. Can be repeated: afterwards it only returns the asset. */
@UseCase
public interface ConfirmUploadUseCase {

  Either<AssetFailure, AssetView> handle(ConfirmUpload command);

  record ConfirmUpload(UUID userId, UUID assetId) {}
}
