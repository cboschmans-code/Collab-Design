package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.view.StateView;
import com.schippernaasttilde.collab.canvas.application.view.VersionView;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import io.vavr.control.Either;
import java.util.List;
import java.util.UUID;

public interface ManageVersions {

  /**
   * @param before only older ones, or null
   */
  Either<CanvasError, List<VersionView>> list(UUID userId, UUID documentId, Long before, int limit);

  /** Names the latest one. */
  Either<CanvasError, VersionView> name(UUID userId, UUID documentId, String name);

  Either<CanvasError, StateView> state(UUID userId, UUID documentId, long version);
}
