package com.schippernaasttilde.collab.assets.domain.service;

import com.schippernaasttilde.collab.assets.domain.error.AssetError;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.QuotaExceeded;
import io.vavr.control.Either;

/** How much a workspace may store. */
public record QuotaPolicy(long quotaBytes) {

  public Either<AssetError, Void> mayAdd(long usedBytes, long newBytes) {
    return newBytes <= quotaBytes - usedBytes
        ? Either.right(null)
        : Either.left(new QuotaExceeded(quotaBytes));
  }
}
