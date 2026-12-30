package com.schippernaasttilde.collab.worker.application.service.search;

import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import com.schippernaasttilde.collab.worker.application.port.in.search.RemoveFromIndexUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.search.RemoveFromIndexUseCase.RemoveFromIndex;
import com.schippernaasttilde.collab.worker.application.port.out.WorkerMetrics;
import com.schippernaasttilde.collab.worker.application.port.out.search.SearchIndex;

public class RemoveFromIndexHandler implements RemoveFromIndexUseCase {

  private final SearchIndex index;
  private final WorkerMetrics metrics;

  public RemoveFromIndexHandler(SearchIndex index, WorkerMetrics metrics) {
    this.index = index;
    this.metrics = metrics;
  }

  @Override
  @UseCaseTransaction
  public void handle(RemoveFromIndex command) {
    metrics.run("search", () -> index.remove(command.id(), command.at()));
  }
}
