package com.schippernaasttilde.collab.worker.application.port.in.canvasrender;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.util.UUID;

/** Reports that there will be no file, so that nobody waits for it. */
@UseCase
public interface GiveUpOnExportUseCase {

  void handle(GiveUpOnExport command);

  record GiveUpOnExport(UUID workspaceId, UUID exportId, UUID documentId) {}
}
