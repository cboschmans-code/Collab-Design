package com.schippernaasttilde.collab.worker.application.service.canvasrender;

import com.schippernaasttilde.collab.worker.application.port.in.canvasrender.MakeNextThumbnail;
import com.schippernaasttilde.collab.worker.application.port.out.ObjectStore;
import com.schippernaasttilde.collab.worker.application.port.out.WorkerMetrics;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.ScratchSpace;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.Thumbnailer;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.CanvasRenderer;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.CanvasRenderer.Drawing;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.Canvases;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.DueThumbnail;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.RenderResultPublisher;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.ThumbnailSchedule;
import com.schippernaasttilde.collab.worker.domain.service.assetprocessing.ThumbnailPolicy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class MakeNextThumbnailHandler implements MakeNextThumbnail {

  private static final Logger LOG = LoggerFactory.getLogger(MakeNextThumbnailHandler.class);

  private static final int THUMBNAIL_SIDE = 1024;

  /** Twice as large as the thumbnail: making it smaller afterwards gives smoother lines. */
  private static final int OVERVIEW_WIDTH = 2 * THUMBNAIL_SIDE;

  private static final int OVERVIEW_HEIGHT = 2 * 640;

  private final Canvases canvases;
  private final CanvasRenderer renderer;
  private final ThumbnailSchedule schedule;
  private final PictureLinks links;
  private final ScratchSpace scratchSpace;
  private final Thumbnailer thumbnailer;
  private final ObjectStore objects;
  private final RenderResultPublisher results;
  private final WorkerMetrics metrics;

  public MakeNextThumbnailHandler(
      Canvases canvases,
      CanvasRenderer renderer,
      ThumbnailSchedule schedule,
      PictureLinks links,
      ScratchSpace scratchSpace,
      Thumbnailer thumbnailer,
      ObjectStore objects,
      RenderResultPublisher results,
      WorkerMetrics metrics) {
    this.canvases = canvases;
    this.renderer = renderer;
    this.schedule = schedule;
    this.links = links;
    this.scratchSpace = scratchSpace;
    this.thumbnailer = thumbnailer;
    this.objects = objects;
    this.results = results;
    this.metrics = metrics;
  }

  @Override
  public boolean makeNext() {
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
    var pictures =
        links.to(canvases.ownPictures(it.documentId(), content.pictures()), picture -> false);
    try (var scratch = scratchSpace.open()) {
      var overview = scratch.file("overview.png");
      var drawing = new Drawing(content.state(), pictures);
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
}
