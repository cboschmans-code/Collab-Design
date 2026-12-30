package com.schippernaasttilde.collab.worker.application.port.in.canvasrender;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.util.UUID;

/** The thumbnail follows soon, once for all changes that come in the meantime. */
@UseCase
public interface ScheduleThumbnailUseCase {

  void handle(ScheduleThumbnail command);

  record ScheduleThumbnail(UUID workspaceId, UUID documentId) {}
}
