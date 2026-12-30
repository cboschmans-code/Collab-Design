package com.schippernaasttilde.collab.worker.application.service.canvasrender;

import com.schippernaasttilde.collab.worker.application.port.in.canvasrender.GiveUpOnExportUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.canvasrender.GiveUpOnExportUseCase.GiveUpOnExport;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.RenderResultPublisher;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.RenderResultPublisher.Export;

public class GiveUpOnExportHandler implements GiveUpOnExportUseCase {

  private final RenderResultPublisher results;

  public GiveUpOnExportHandler(RenderResultPublisher results) {
    this.results = results;
  }

  @Override
  public void handle(GiveUpOnExport command) {
    results.exportFailed(
        new Export(command.workspaceId(), command.exportId(), command.documentId()),
        "Every attempt failed");
  }
}
