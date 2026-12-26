package com.schippernaasttilde.collab.worker.application.port.in.retention;

/** Has no expected failures. What fails is logged and counted, and the next run does it again. */
public interface RunRetention {

  void runDaily();

  void runHourlyCleanup();
}
