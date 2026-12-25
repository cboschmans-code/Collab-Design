package com.schippernaasttilde.collab.assets.domain.error;

import com.schippernaasttilde.collab.assets.domain.model.AssetId;
import com.schippernaasttilde.collab.assets.domain.model.Status;
import java.util.List;

/** What can go wrong as expected. Never holds a file name, because errors may be logged. */
public sealed interface AssetError {

  sealed interface InvalidInput extends AssetError {
    /** Nothing is left of it without the characters we remove. */
    record InvalidFileName() implements InvalidInput {}

    record InvalidContentType() implements InvalidInput {}

    record InvalidFileSize(long sizeBytes, long maxSizeBytes) implements InvalidInput {}
  }

  /** Every invalid field of one request. */
  record InvalidUpload(List<InvalidInput> errors) implements AssetError {}

  record QuotaExceeded(long quotaBytes) implements AssetError {}

  /** The object is not there, or not as large as announced. */
  record UploadIncomplete(AssetId id) implements AssetError {}

  /** Also when it exists but the caller may not see it. */
  record AssetNotFound(AssetId id) implements AssetError {}

  record NotPermitted() implements AssetError {}

  record AssetNotReady(AssetId id, Status status) implements AssetError {}

  record ThumbnailNotFound(AssetId id) implements AssetError {}

  record IllegalTransition(AssetId id, Status from, Status to) implements AssetError {}
}
