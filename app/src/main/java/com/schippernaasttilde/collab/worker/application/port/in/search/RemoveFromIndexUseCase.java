package com.schippernaasttilde.collab.worker.application.port.in.search;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.time.Instant;
import java.util.UUID;

/** A message, document or file, with everything in it. Can be repeated, and may arrive late. */
@UseCase
public interface RemoveFromIndexUseCase {

  void handle(RemoveFromIndex command);

  record RemoveFromIndex(UUID id, Instant at) {}
}
