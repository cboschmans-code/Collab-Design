package com.schippernaasttilde.collab.canvas.application.port.out;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ExportQueries {

  List<UUID> requestedBefore(Instant cutoff, int limit);

  /**
   * @param objectKey null without a file
   */
  record Expired(UUID id, String objectKey) {}

  List<Expired> createdBefore(Instant cutoff, int limit);

  void delete(List<UUID> ids);
}
