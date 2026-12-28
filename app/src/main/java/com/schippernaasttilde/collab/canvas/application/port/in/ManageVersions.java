package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.view.StateView;
import com.schippernaasttilde.collab.canvas.application.view.VersionView;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.List;
import java.util.UUID;

@UseCase
public interface ManageVersions {

  /**
   * @param before only older ones, or null
   */
  Either<CanvasFailure, List<VersionView>> list(
      UUID userId, UUID documentId, Long before, int limit);

  /** Names the latest one. */
  Either<CanvasFailure, VersionView> name(UUID userId, UUID documentId, String name);

  Either<CanvasFailure, StateView> state(UUID userId, UUID documentId, long version);
}
