package com.schippernaasttilde.collab.assets.application.port.out;

import com.schippernaasttilde.collab.assets.application.view.SignedUrl;
import java.util.OptionalLong;

/** Throws DependencyUnavailable when storage does not answer. Presigning works without it. */
public interface ObjectStore {

  /** For one PUT of exactly this type and size. */
  SignedUrl presignUpload(String key, String contentType, long sizeBytes);

  SignedUrl presignDownload(String key, String contentType, String contentDisposition);

  SignedUrl presignThumbnail(String key);

  /** Empty when there is no such object. */
  OptionalLong size(String key);

  /** False when there is nothing to copy. */
  boolean copy(String from, String to);

  /** Also succeeds when there is no such object. */
  void delete(String key);
}
