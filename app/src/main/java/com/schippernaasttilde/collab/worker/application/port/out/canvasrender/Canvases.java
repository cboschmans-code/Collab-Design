package com.schippernaasttilde.collab.worker.application.port.out.canvasrender;

import com.schippernaasttilde.collab.worker.domain.model.canvasrender.CanvasContent;
import com.schippernaasttilde.collab.worker.domain.model.canvasrender.Picture;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The canvas and assets modules. */
public interface Canvases {

  /** Empty when the document is deleted. */
  Optional<CanvasContent> latest(UUID documentId);

  Optional<CanvasContent> version(UUID documentId, long version);

  /** Only files of the canvas itself, because everyone who can open it sees its thumbnail. */
  List<Picture> ownPictures(UUID documentId, Set<UUID> assetIds);

  /** What this person sees in the editor. */
  List<Picture> picturesFor(UUID userId, Set<UUID> assetIds);
}
