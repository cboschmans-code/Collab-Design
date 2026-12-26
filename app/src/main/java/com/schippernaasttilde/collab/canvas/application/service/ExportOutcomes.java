package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.domain.model.CanvasExport;
import com.schippernaasttilde.collab.canvas.domain.model.ExportId;
import com.schippernaasttilde.collab.canvas.domain.repository.ExportRepository;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.transaction.annotation.Transactional;

/** Its own bean, so that every outcome has its own transaction. */
public class ExportOutcomes {

  private final ExportRepository exports;

  public ExportOutcomes(ExportRepository exports) {
    this.exports = exports;
  }

  @Transactional
  public void apply(UUID exportId, Consumer<CanvasExport> outcome) {
    exports
        .findAndLock(new ExportId(exportId))
        .ifPresent(it -> {
          outcome.accept(it);
          exports.save(it);
        });
  }
}
