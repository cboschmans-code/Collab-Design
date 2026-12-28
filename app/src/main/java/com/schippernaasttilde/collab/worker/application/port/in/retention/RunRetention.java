package com.schippernaasttilde.collab.worker.application.port.in.retention;

import com.schippernaasttilde.collab.shared.usecase.UseCase;

/** Has no expected failures. What fails is logged and counted, and the next run does it again. */
@UseCase
public interface RunRetention {

  void runDaily();

  void runHourlyCleanup();
}
