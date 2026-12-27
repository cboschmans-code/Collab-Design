package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.domain.model.CanvasExport;
import com.schippernaasttilde.collab.canvas.domain.model.ExportId;
import com.schippernaasttilde.collab.canvas.domain.repository.ExportRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import java.util.UUID;
import java.util.function.Consumer;

/** Its own bean, so that every outcome has its own transaction. */
public class ExportOutcomes {

  private final ExportRepository exports;

  public ExportOutcomes(ExportRepository exports) {
    this.exports = exports;
  }

  @UseCaseTransaction
  public void apply(UUID exportId, Consumer<CanvasExport> outcome) {
    exports
        .findAndLock(new ExportId(exportId))
        .ifPresent(it -> {
          outcome.accept(it);
          exports.save(it);
        });
  }
}
