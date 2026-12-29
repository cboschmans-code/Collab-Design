package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;

@UseCase
public interface CleanUpExports {

  /** Those that the worker never answered. */
  void failStuck();

  /** Deletes old exports with their files. */
  void deleteExpired();
}
