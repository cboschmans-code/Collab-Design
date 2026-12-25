package com.schippernaasttilde.collab.assets.application.port.in;

import com.schippernaasttilde.collab.assets.OwnerType;
import com.schippernaasttilde.collab.assets.application.view.AssetView;
import com.schippernaasttilde.collab.assets.application.view.SignedUrl;
import com.schippernaasttilde.collab.assets.domain.error.AssetError;
import io.vavr.control.Either;
import java.util.Map;
import java.util.UUID;

public interface UploadAssets {

  Either<AssetError, UploadTicket> requestUpload(RequestUpload command);

  /** For the uploader. Can be repeated: afterwards it only returns the asset. */
  Either<AssetError, AssetView> confirmUpload(UUID userId, UUID assetId);

  record RequestUpload(
      UUID userId,
      UUID workspaceId,
      OwnerType ownerType,
      UUID ownerId,
      String fileName,
      String contentType,
      long sizeBytes) {}

  record UploadTicket(UUID assetId, SignedUrl url, Map<String, String> headers) {}
}
