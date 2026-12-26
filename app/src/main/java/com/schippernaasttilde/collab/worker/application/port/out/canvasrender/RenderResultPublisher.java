package com.schippernaasttilde.collab.worker.application.port.out.canvasrender;

import com.schippernaasttilde.collab.worker.domain.model.canvasrender.DueThumbnail;
import com.schippernaasttilde.collab.worker.domain.model.canvasrender.RequestedExport;

/** Returns when the result is safe, and throws when it is not. */
public interface RenderResultPublisher {

  void thumbnailCreated(DueThumbnail thumbnail, long version, String key);

  void exportCompleted(RequestedExport export);

  /**
   * @param reason for us, not for users
   */
  void exportFailed(RequestedExport export, String reason);
}
