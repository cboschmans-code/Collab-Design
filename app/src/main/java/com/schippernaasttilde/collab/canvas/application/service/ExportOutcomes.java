package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.domain.model.CanvasExport;
import com.schippernaasttilde.collab.canvas.domain.model.ExportId;
import com.schippernaasttilde.collab.canvas.domain.repository.ExportRepository;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Its own bean, so that each export that is cleaned up has its own transaction. */
public class ExportOutcomes {

  private static final Logger LOG = LoggerFactory.getLogger(ExportOutcomes.class);

  private final ExportRepository exports;

  public ExportOutcomes(ExportRepository exports) {
    this.exports = exports;
  }

  @UseCaseTransaction
  public void complete(UUID exportId, String objectKey) {
    apply(exportId, it -> it.complete(objectKey));
  }

  @UseCaseTransaction
  public void fail(UUID exportId, String reason) {
    LOG.warn("Export {} failed: {}", exportId, reason);
    apply(exportId, it -> it.fail(reason));
  }

  private void apply(UUID exportId, Consumer<CanvasExport> outcome) {
    exports
        .findAndLock(new ExportId(exportId))
        .ifPresent(it -> {
          outcome.accept(it);
          exports.save(it);
        });
  }
}
