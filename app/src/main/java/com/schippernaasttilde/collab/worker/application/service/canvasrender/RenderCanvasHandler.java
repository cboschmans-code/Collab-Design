package com.schippernaasttilde.collab.worker.application.service.canvasrender;

import com.schippernaasttilde.collab.worker.application.port.in.canvasrender.RenderCanvas;
import com.schippernaasttilde.collab.worker.application.port.out.ObjectStore;
import com.schippernaasttilde.collab.worker.application.port.out.WorkerMetrics;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.ScratchSpace;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.Thumbnailer;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.CanvasRenderer;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.CanvasRenderer.Drawing;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.Canvases;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.DueThumbnail;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.Picture;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.RenderResultPublisher;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.RenderResultPublisher.Export;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.ThumbnailSchedule;
import com.schippernaasttilde.collab.worker.domain.model.canvasrender.RequestedExport;
import com.schippernaasttilde.collab.worker.domain.service.assetprocessing.ThumbnailPolicy;
import com.schippernaasttilde.collab.worker.domain.service.canvasrender.PicturePolicy;
import java.net.URI;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RenderCanvasHandler implements RenderCanvas {

  private static final Logger LOG = LoggerFactory.getLogger(RenderCanvasHandler.class);

  private static final int THUMBNAIL_SIDE = 1024;

  /** Twice as large as the thumbnail: making it smaller afterwards gives smoother lines. */
  private static final int OVERVIEW_WIDTH = 2 * THUMBNAIL_SIDE;

  private static final int OVERVIEW_HEIGHT = 2 * 640;

  private final Canvases canvases;
  private final CanvasRenderer renderer;
  private final ThumbnailSchedule schedule;
  private final ScratchSpace scratchSpace;
  private final Thumbnailer thumbnailer;
  private final ObjectStore objects;
  private final RenderResultPublisher results;
  private final WorkerMetrics metrics;

  public RenderCanvasHandler(
      Canvases canvases,
      CanvasRenderer renderer,
      ThumbnailSchedule schedule,
      ScratchSpace scratchSpace,
      Thumbnailer thumbnailer,
      ObjectStore objects,
      RenderResultPublisher results,
      WorkerMetrics metrics) {
    this.canvases = canvases;
    this.renderer = renderer;
    this.schedule = schedule;
    this.scratchSpace = scratchSpace;
    this.thumbnailer = thumbnailer;
    this.objects = objects;
    this.results = results;
    this.metrics = metrics;
  }

  @Override
  public void onCanvasChanged(UUID workspaceId, UUID documentId) {
    schedule.add(new DueThumbnail(workspaceId, documentId));
  }

  @Override
  public boolean makeNextThumbnail() {
    var turn = schedule.next();
    turn.ifPresent(it -> {
      try {
        metrics.run("thumbnails", () -> thumbnail(it.thumbnail()));
        schedule.done(it);
      } catch (RuntimeException e) {
        LOG.warn("No thumbnail of canvas {}: {}", it.thumbnail().documentId(), e.toString());
        schedule.failed(it);
      }
    });
    return turn.isPresent();
  }

  private void thumbnail(DueThumbnail it) {
    var content = canvases.latest(it.documentId()).orElse(null);
    if (content == null) {
      return; // deleted in the meantime
    }
    var links = new HashMap<UUID, URI>();
    for (var picture : canvases.ownPictures(it.documentId(), content.pictures())) {
      link(picture, false, links);
    }
    try (var scratch = scratchSpace.open()) {
      var overview = scratch.file("overview.png");
      var drawing = new Drawing(content.state(), links);
      if (!renderer.drawOverview(drawing, OVERVIEW_WIDTH, OVERVIEW_HEIGHT, overview)) {
        LOG.warn("Canvas {} cannot be drawn", it.documentId());
        return;
      }
      var thumbnail = scratch.file("thumbnail.webp");
      if (!thumbnailer.shrink(overview, THUMBNAIL_SIDE, thumbnail)) {
        throw new IllegalStateException("Could not make the picture smaller");
      }
      var key = ThumbnailPolicy.key(it.workspaceId(), it.documentId(), THUMBNAIL_SIDE);
      objects.putThumbnail(key, thumbnail);
      results.thumbnailCreated(it, content.version(), key);
    }
  }

  @Override
  public void export(WantedExport it) {
    metrics.run("exports", () -> make(requested(it)));
  }

  private void make(RequestedExport it) {
    var content = canvases.version(it.documentId(), it.snapshotVersion()).orElse(null);
    if (content == null) {
      results.exportFailed(reference(it), "The version is gone");
      return;
    }
    var links = new HashMap<UUID, URI>();
    for (var picture : canvases.picturesFor(it.requestedBy(), content.pictures())) {
      link(picture, showsOriginal(picture), links);
    }
    try (var scratch = scratchSpace.open()) {
      var file = scratch.file("export." + it.format().extension());
      var drawing = new Drawing(content.state(), links);
      if (!renderer.drawPage(drawing, it.format().extension(), it.pageId(), it.scale(), file)) {
        LOG.warn("Canvas {} cannot be drawn", it.documentId());
        results.exportFailed(reference(it), "It cannot be drawn");
        return;
      }
      objects.putExport(it.key(), it.format().contentType(), file);
      results.exportCompleted(reference(it), it.key());
    }
  }

  private static boolean showsOriginal(Picture it) {
    return PicturePolicy.showsOriginal(it.contentType(), it.sizeBytes(), it.thumbnailKey() != null);
  }

  private void link(Picture it, boolean original, Map<UUID, URI> links) {
    if (original) {
      links.put(it.assetId(), objects.linkToUpload(it.objectKey()));
    } else if (it.thumbnailKey() != null) {
      links.put(it.assetId(), objects.linkToThumbnail(it.thumbnailKey()));
    }
  }

  @Override
  public void giveUp(WantedExport it) {
    results.exportFailed(reference(requested(it)), "Every attempt failed");
  }

  private static Export reference(RequestedExport it) {
    return new Export(it.workspaceId(), it.exportId(), it.documentId());
  }

  private static RequestedExport requested(WantedExport it) {
    return new RequestedExport(
        it.workspaceId(),
        it.exportId(),
        it.documentId(),
        it.snapshotVersion(),
        switch (it.format()) {
          case PNG -> RequestedExport.Format.PNG;
          case PDF -> RequestedExport.Format.PDF;
        },
        it.pageId(),
        it.scale(),
        it.requestedBy());
  }
}
