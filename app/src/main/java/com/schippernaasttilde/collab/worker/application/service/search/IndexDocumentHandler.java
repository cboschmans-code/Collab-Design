package com.schippernaasttilde.collab.worker.application.service.search;

import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import com.schippernaasttilde.collab.worker.application.port.in.search.IndexDocumentUseCase;
import com.schippernaasttilde.collab.worker.application.port.in.search.IndexDocumentUseCase.IndexDocument;
import com.schippernaasttilde.collab.worker.application.port.out.WorkerMetrics;
import com.schippernaasttilde.collab.worker.application.port.out.search.SearchEntry;
import com.schippernaasttilde.collab.worker.application.port.out.search.SearchIndex;
import com.schippernaasttilde.collab.worker.domain.service.search.SearchTextBuilder;

public class IndexDocumentHandler implements IndexDocumentUseCase {

  private final SearchIndex index;
  private final WorkerMetrics metrics;

  public IndexDocumentHandler(SearchIndex index, WorkerMetrics metrics) {
    this.index = index;
    this.metrics = metrics;
  }

  @Override
  @UseCaseTransaction
  public void handle(IndexDocument command) {
    metrics.run(
        "search",
        () -> {
          index.upsert(
              new SearchEntry(
                  command.documentId(),
                  command.workspaceId(),
                  SearchEntry.Kind.DOCUMENT,
                  command.documentId(),
                  SearchEntry.ContainerKind.DOCUMENT,
                  null,
                  SearchTextBuilder.build(command.title()),
                  SearchTextBuilder.build(command.text()),
                  // Not the snapshot version: a rename changes the title, but not the content.
                  command.at().toEpochMilli(),
                  command.at()),
              command.at());
        });
  }
}
