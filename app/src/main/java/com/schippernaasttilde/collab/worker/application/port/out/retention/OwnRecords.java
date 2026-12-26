package com.schippernaasttilde.collab.worker.application.port.out.retention;

import java.time.Instant;
import java.util.UUID;

/** Clean-up of the worker schema. */
public interface OwnRecords {

  int deleteNotificationsBefore(Instant cutoff);

  int deleteProcessedEventsBefore(Instant cutoff);

  int deleteSearchRemovalsBefore(Instant cutoff);

  void deleteWorkspace(UUID workspaceId);
}
