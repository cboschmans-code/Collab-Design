package com.schippernaasttilde.collab.worker.application.service.canvasrender;

import com.schippernaasttilde.collab.worker.application.port.out.ObjectStore;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.Picture;
import java.net.URI;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/** Where the renderer reads the files that a canvas shows. */
public class PictureLinks {

  private final ObjectStore objects;

  public PictureLinks(ObjectStore objects) {
    this.objects = objects;
  }

  /** Without those that have no file that we may show. */
  Map<UUID, URI> to(Collection<Picture> pictures, Predicate<Picture> showsOriginal) {
    var links = new HashMap<UUID, URI>();
    for (var it : pictures) {
      if (showsOriginal.test(it)) {
        links.put(it.assetId(), objects.linkToUpload(it.objectKey()));
      } else if (it.thumbnailKey() != null) {
        links.put(it.assetId(), objects.linkToThumbnail(it.thumbnailKey()));
      }
    }
    return links;
  }
}
