package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.view.ExportView;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

@UseCase
public interface QueryExports {

  /** Only for who asked for it, while they can open the document. */
  Either<CanvasFailure, ExportView> export(UUID userId, UUID exportId);
}
