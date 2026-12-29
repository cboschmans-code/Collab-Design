package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.view.StateView;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

@UseCase
public interface QueryStates {

  Either<CanvasFailure, StateView> latest(UUID userId, UUID documentId);

  /** For canvas sync, which checks access itself. */
  Either<CanvasFailure, StateView> latest(UUID documentId);
}
