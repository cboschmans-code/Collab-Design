package com.schippernaasttilde.collab.worker.application.service.search;

import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import com.schippernaasttilde.collab.worker.application.port.in.search.IndexMessageUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.search.IndexMessageUseCase.IndexMessage;
import com.schippernaasttilde.collab.worker.application.port.out.WorkerMetrics;
import com.schippernaasttilde.collab.worker.application.port.out.search.SearchEntry;
import com.schippernaasttilde.collab.worker.application.port.out.search.SearchIndex;

public class IndexMessageHandler implements IndexMessageUseCase {

  private final SearchIndex index;
  private final IndexedText texts;
  private final WorkerMetrics metrics;

  public IndexMessageHandler(SearchIndex index, IndexedText texts, WorkerMetrics metrics) {
    this.index = index;
    this.texts = texts;
    this.metrics = metrics;
  }

  @Override
  @UseCaseTransaction
  public void handle(IndexMessage command) {
    metrics.run(
        "search",
        () -> {
          index.upsert(
              new SearchEntry(
                  command.messageId(),
                  command.workspaceId(),
                  SearchEntry.Kind.MESSAGE,
                  command.channelId(),
                  SearchEntry.ContainerKind.CHANNEL,
                  command.authorId(),
                  null,
                  texts.of(command.text()),
                  command.at().toEpochMilli(),
                  command.at()),
              command.at());
        });
  }
}
