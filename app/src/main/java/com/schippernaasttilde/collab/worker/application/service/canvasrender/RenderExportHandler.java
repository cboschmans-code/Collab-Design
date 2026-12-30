package com.schippernaasttilde.collab.worker.application.service.canvasrender;

import com.schippernaasttilde.collab.worker.application.port.in.canvasrender.RenderExportUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.canvasrender.RenderExportUseCase.RenderExport;
import com.schippernaasttilde.collab.worker.application.port.out.ObjectStore;
import com.schippernaasttilde.collab.worker.application.port.out.WorkerMetrics;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.ScratchSpace;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.CanvasRenderer;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.CanvasRenderer.Drawing;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.Canvases;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.Picture;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.RenderResultPublisher;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.RenderResultPublisher.Export;
import com.schippernaasttilde.collab.worker.domain.model.canvasrender.RequestedExport;
import com.schippernaasttilde.collab.worker.domain.service.canvasrender.PicturePolicy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class RenderExportHandler implements RenderExportUseCase {

  private static final Logger LOG = LoggerFactory.getLogger(RenderExportHandler.class);

  private final Canvases canvases;
  private final CanvasRenderer renderer;
  private final PictureLinks links;
  private final ScratchSpace scratchSpace;
  private final ObjectStore objects;
  private final RenderResultPublisher results;
  private final WorkerMetrics metrics;

  public RenderExportHandler(
      Canvases canvases,
      CanvasRenderer renderer,
      PictureLinks links,
      ScratchSpace scratchSpace,
      ObjectStore objects,
      RenderResultPublisher results,
      WorkerMetrics metrics) {
    this.canvases = canvases;
    this.renderer = renderer;
    this.links = links;
    this.scratchSpace = scratchSpace;
    this.objects = objects;
    this.results = results;
    this.metrics = metrics;
  }

  @Override
  public void handle(RenderExport command) {
    metrics.run("exports", () -> make(requested(command)));
  }

  private void make(RequestedExport it) {
    var content = canvases.version(it.documentId(), it.snapshotVersion()).orElse(null);
    if (content == null) {
      results.exportFailed(reference(it), "The version is gone");
      return;
    }
    var pictures =
        links.to(
            canvases.picturesFor(it.requestedBy(), content.pictures()),
            RenderExportHandler::showsOriginal);
    try (var scratch = scratchSpace.open()) {
      var file = scratch.file("export." + it.format().extension());
      var drawing = new Drawing(content.state(), pictures);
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

  private static Export reference(RequestedExport it) {
    return new Export(it.workspaceId(), it.exportId(), it.documentId());
  }

  private static RequestedExport requested(RenderExport it) {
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
