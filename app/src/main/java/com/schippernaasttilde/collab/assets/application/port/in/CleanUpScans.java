package com.schippernaasttilde.collab.assets.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;

/** For the scheduled job. */
@UseCase
public interface CleanUpScans {

  /** Gives up on scans that take too long. */
  void failStuckScans();
}
