package com.schippernaasttilde.collab.worker.application.service.search;

import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import com.schippernaasttilde.collab.worker.application.port.out.WorkerMetrics;
import com.schippernaasttilde.collab.worker.application.port.out.search.SearchEntry;
import com.schippernaasttilde.collab.worker.application.port.out.search.SearchIndex;
import com.schippernaasttilde.collab.worker.domain.service.search.SearchTextBuilder;
import java.time.Instant;
import java.util.UUID;

/** Makes a file findable, once it is scanned. Can be repeated, and may come late. */
public class FileIndexing {

  /**
   * @param containerId the channel, or the document when {@code inDocument}
   * @param uploadedBy null when unknown
   */
  public record IndexedFile(
      UUID workspaceId,
      UUID assetId,
      UUID containerId,
      boolean inDocument,
      UUID uploadedBy,
      String fileName,
      Instant at) {}

  private final SearchIndex index;
  private final WorkerMetrics metrics;

  public FileIndexing(SearchIndex index, WorkerMetrics metrics) {
    this.index = index;
    this.metrics = metrics;
  }

  @UseCaseTransaction
  public void add(IndexedFile it) {
    metrics.run(
        "search",
        () -> {
          index.upsert(
              new SearchEntry(
                  it.assetId(),
                  it.workspaceId(),
                  SearchEntry.Kind.FILE,
                  it.containerId(),
                  it.inDocument()
                      ? SearchEntry.ContainerKind.DOCUMENT
                      : SearchEntry.ContainerKind.CHANNEL,
                  it.uploadedBy(),
                  SearchTextBuilder.build(it.fileName()),
                  null,
                  it.at().toEpochMilli(),
                  it.at()),
              it.at());
        });
  }
}
