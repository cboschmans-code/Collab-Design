package com.schippernaasttilde.collab.canvas.application.port.out;

import java.time.Duration;

public interface CanvasMetrics {

  void snapshotStored(long bytes, Duration took);

  void snapshotConflict();

  void projectionInvalid();

  void accessChecked(String result);
}
