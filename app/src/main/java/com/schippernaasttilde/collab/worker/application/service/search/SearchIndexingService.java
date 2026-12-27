package com.schippernaasttilde.collab.worker.application.service.search;

import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import com.schippernaasttilde.collab.worker.application.port.in.search.IndexContent;
import com.schippernaasttilde.collab.worker.application.port.out.UserDirectory;
import com.schippernaasttilde.collab.worker.application.port.out.WorkerMetrics;
import com.schippernaasttilde.collab.worker.application.port.out.search.SearchEntry;
import com.schippernaasttilde.collab.worker.application.port.out.search.SearchIndex;
import com.schippernaasttilde.collab.worker.domain.service.MentionText;
import com.schippernaasttilde.collab.worker.domain.service.search.SearchTextBuilder;
import java.time.Instant;
import java.util.UUID;

public class SearchIndexingService implements IndexContent {

  private final SearchIndex index;
  private final UserDirectory users;
  private final WorkerMetrics metrics;

  public SearchIndexingService(SearchIndex index, UserDirectory users, WorkerMetrics metrics) {
    this.index = index;
    this.users = users;
    this.metrics = metrics;
  }

  @Override
  @UseCaseTransaction
  public void onMessageCreated(IndexedMessage it) {
    metrics.run(
        "search",
        () -> {
          index.upsert(
              new SearchEntry(
                  it.messageId(),
                  it.workspaceId(),
                  SearchEntry.Kind.MESSAGE,
                  it.channelId(),
                  SearchEntry.ContainerKind.CHANNEL,
                  it.authorId(),
                  null,
                  messageText(it.text()),
                  it.at().toEpochMilli(),
                  it.at()),
              it.at());
        });
  }

  @Override
  @UseCaseTransaction
  public void onMessageEdited(UUID messageId, String text, Instant at) {
    metrics.run(
        "search",
        () -> {
          index.updateBody(messageId, messageText(text), at.toEpochMilli());
        });
  }

  private String messageText(String text) {
    return SearchTextBuilder.build(
        MentionText.withNames(text, users.names(MentionText.mentioned(text))));
  }

  @Override
  @UseCaseTransaction
  public void onCanvasUpdated(IndexedDocument it) {
    metrics.run(
        "search",
        () -> {
          index.upsert(
              new SearchEntry(
                  it.documentId(),
                  it.workspaceId(),
                  SearchEntry.Kind.DOCUMENT,
                  it.documentId(),
                  SearchEntry.ContainerKind.DOCUMENT,
                  null,
                  SearchTextBuilder.build(it.title()),
                  SearchTextBuilder.build(it.text()),
                  // Not the snapshot version: a rename changes the title, but not the content.
                  it.at().toEpochMilli(),
                  it.at()),
              it.at());
        });
  }

  @Override
  @UseCaseTransaction
  public void onFileReady(IndexedFile it) {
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

  @Override
  @UseCaseTransaction
  public void onRemoved(UUID id, Instant at) {
    metrics.run(
        "search",
        () -> {
          index.remove(id, at);
        });
  }
}
