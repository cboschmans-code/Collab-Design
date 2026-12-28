package com.schippernaasttilde.collab.worker.application.port.in.canvasrender;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.util.UUID;

/** Pictures of canvases. Everything can be repeated. */
@UseCase
public interface RenderCanvas {

  /**
   * @param pageId null for the first page
   * @param scale pixels per unit of the canvas
   */
  record WantedExport(
      UUID workspaceId,
      UUID exportId,
      UUID documentId,
      long snapshotVersion,
      Format format,
      String pageId,
      double scale,
      UUID requestedBy) {

    public enum Format {
      PNG,
      PDF
    }
  }

  /** Its thumbnail follows soon, once for all changes that come in the meantime. */
  void onCanvasChanged(UUID workspaceId, UUID documentId);

  /**
   * Makes the thumbnail that has waited longest. One that fails is tried again later.
   *
   * @return whether there was one to make
   */
  boolean makeNextThumbnail();

  /** Makes the file and reports it. Throws when it may succeed at another time. */
  void export(WantedExport export);

  /** Reports that there will be no file, so that nobody waits for it. */
  void giveUp(WantedExport export);
}
