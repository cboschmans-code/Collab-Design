package com.schippernaasttilde.collab.worker.application.port.out;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

public interface ObjectStore {

  /**
   * @return the SHA-256 of the file, or empty when there is no such upload
   */
  Optional<String> download(String key, Path to);

  void putThumbnail(String key, Path file);

  void putExport(String key, String contentType, Path file);

  /** For canvas-render, which has no credentials. Works for a short time. */
  URI linkToUpload(String key);

  URI linkToThumbnail(String key);

  /** From the bucket each key belongs to. Ignores what is gone already. */
  void delete(List<String> keys);
}
