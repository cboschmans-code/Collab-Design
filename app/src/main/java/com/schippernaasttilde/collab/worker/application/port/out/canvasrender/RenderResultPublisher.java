package com.schippernaasttilde.collab.worker.application.port.out.canvasrender;

import java.util.UUID;

/** Returns when the result is safe, and throws when it is not. */
public interface RenderResultPublisher {

  record Export(UUID workspaceId, UUID exportId, UUID documentId) {}

  void thumbnailCreated(DueThumbnail thumbnail, long version, String key);

  void exportCompleted(Export export, String key);

  /**
   * @param reason for us, not for users
   */
  void exportFailed(Export export, String reason);
}
