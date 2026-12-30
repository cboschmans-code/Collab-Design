package com.schippernaasttilde.collab.worker.application.service.search;

import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import com.schippernaasttilde.collab.worker.application.port.in.search.IndexEditedMessageUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.search.IndexEditedMessageUseCase.IndexEditedMessage;
import com.schippernaasttilde.collab.worker.application.port.out.WorkerMetrics;
import com.schippernaasttilde.collab.worker.application.port.out.search.SearchIndex;

public class IndexEditedMessageHandler implements IndexEditedMessageUseCase {

  private final SearchIndex index;
  private final IndexedText texts;
  private final WorkerMetrics metrics;

  public IndexEditedMessageHandler(SearchIndex index, IndexedText texts, WorkerMetrics metrics) {
    this.index = index;
    this.texts = texts;
    this.metrics = metrics;
  }

  @Override
  @UseCaseTransaction
  public void handle(IndexEditedMessage command) {
    metrics.run(
        "search",
        () ->
            index.updateBody(
                command.messageId(), texts.of(command.text()), command.at().toEpochMilli()));
  }
}
