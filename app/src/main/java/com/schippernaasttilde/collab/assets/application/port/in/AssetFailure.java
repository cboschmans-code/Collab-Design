package com.schippernaasttilde.collab.assets.application.port.in;

import java.util.List;

/** Why a use case refused, for the adapters. The domain has its own errors, in AssetError. */
public sealed interface AssetFailure {

  /** Every invalid field of one request, at least one. */
  record InvalidUpload(List<InvalidField> fields) implements AssetFailure {}

  record QuotaExceeded() implements AssetFailure {}

  /** The object is not there, or not as large as announced. */
  record UploadIncomplete() implements AssetFailure {}

  /** Also when it exists but the caller may not see it. */
  record AssetNotFound() implements AssetFailure {}

  record NotPermitted() implements AssetFailure {}

  record AssetNotReady() implements AssetFailure {}

  record ThumbnailNotFound() implements AssetFailure {}

  record IllegalTransition() implements AssetFailure {}

  enum InvalidField {
    FILE_NAME,
    CONTENT_TYPE,
    SIZE,
    /** From the worker, like the next one. */
    SCAN_STATUS,
    THUMBNAIL_KEYS
  }
}
