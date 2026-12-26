package com.schippernaasttilde.collab.worker.application.port.out.canvasrender;

import com.schippernaasttilde.collab.worker.domain.model.canvasrender.RequestedExport;
import java.net.URI;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

public interface CanvasRenderer {

  /**
   * @param pictures where to read each file; one that is not in here is drawn as a grey area
   */
  record Drawing(byte[] state, Map<UUID, URI> pictures) {}

  /**
   * Draws the first page as a PNG of this size, with everything in it.
   *
   * @return false when this can never be drawn. Throws when it may work at another time
   */
  boolean drawOverview(Drawing drawing, int width, int height, Path to);

  /**
   * @param pageId null for the first page
   * @return as above
   */
  boolean drawPage(
      Drawing drawing, RequestedExport.Format format, String pageId, double scale, Path to);
}
