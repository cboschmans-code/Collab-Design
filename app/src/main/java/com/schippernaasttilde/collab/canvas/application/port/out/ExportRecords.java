package com.schippernaasttilde.collab.canvas.application.port.out;

import java.util.Optional;
import java.util.UUID;

/** The table of exports. */
public interface ExportRecords {

  Optional<ExportRecord> findById(UUID id);

  /** Until the transaction ends, others who call this for the same export wait. */
  Optional<ExportRecord> findAndLock(UUID id);

  void save(ExportRecord export);
}
