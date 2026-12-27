package com.schippernaasttilde.collab.assets.application.service;

import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure;
import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure.InvalidField;
import com.schippernaasttilde.collab.assets.domain.error.AssetError;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.InvalidInput;
import java.util.List;

/** From the errors of the domain to those of the use cases. No default, so none is forgotten. */
final class AssetFailures {

  private AssetFailures() {}

  static AssetFailure of(AssetError error) {
    return switch (error) {
      case AssetError.InvalidUpload it ->
          new AssetFailure.InvalidUpload(it.errors().stream().map(AssetFailures::field).toList());
      case InvalidInput it -> new AssetFailure.InvalidUpload(List.of(field(it)));
      case AssetError.QuotaExceeded it -> new AssetFailure.QuotaExceeded();
      case AssetError.UploadIncomplete it -> new AssetFailure.UploadIncomplete();
      case AssetError.AssetNotFound it -> new AssetFailure.AssetNotFound();
      case AssetError.NotPermitted it -> new AssetFailure.NotPermitted();
      case AssetError.AssetNotReady it -> new AssetFailure.AssetNotReady();
      case AssetError.ThumbnailNotFound it -> new AssetFailure.ThumbnailNotFound();
      case AssetError.IllegalTransition it -> new AssetFailure.IllegalTransition();
    };
  }

  private static InvalidField field(InvalidInput error) {
    return switch (error) {
      case InvalidInput.InvalidFileName it -> InvalidField.FILE_NAME;
      case InvalidInput.InvalidContentType it -> InvalidField.CONTENT_TYPE;
      case InvalidInput.InvalidFileSize it -> InvalidField.SIZE;
    };
  }
}
