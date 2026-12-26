package com.schippernaasttilde.collab.worker.application.port.out;

import java.util.function.Supplier;

public interface WorkerMetrics {

  /** Measures how long a job takes. An exception counts as a failure, and goes on. */
  <T> T measure(String job, Supplier<T> work);

  default void run(String job, Runnable work) {
    measure(
        job,
        () -> {
          work.run();
          return null;
        });
  }

  void infected();

  void purged(String kind, int count);
}
