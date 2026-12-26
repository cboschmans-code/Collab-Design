package com.schippernaasttilde.collab.canvas.domain.repository;

import com.schippernaasttilde.collab.canvas.domain.model.CanvasExport;
import com.schippernaasttilde.collab.canvas.domain.model.ExportId;
import java.util.Optional;
import org.jmolecules.ddd.annotation.Repository;

@Repository
public interface ExportRepository {

  Optional<CanvasExport> findById(ExportId id);

  /** Until the transaction ends, others who call this for the same export wait. */
  Optional<CanvasExport> findAndLock(ExportId id);

  void save(CanvasExport export);
}
