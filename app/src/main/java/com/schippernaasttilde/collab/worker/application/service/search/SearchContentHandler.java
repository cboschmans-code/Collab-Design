package com.schippernaasttilde.collab.worker.application.service.search;

import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure;
import com.schippernaasttilde.collab.worker.application.port.in.search.SearchContent;
import com.schippernaasttilde.collab.worker.application.port.out.WorkspaceMembers;
import com.schippernaasttilde.collab.worker.application.port.out.search.ReadableContainers;
import com.schippernaasttilde.collab.worker.application.port.out.search.SearchEntry;
import com.schippernaasttilde.collab.worker.application.port.out.search.SearchIndex;
import com.schippernaasttilde.collab.worker.application.port.out.search.SearchMetrics;
import com.schippernaasttilde.collab.worker.application.service.WorkerFailures;
import com.schippernaasttilde.collab.worker.application.view.SearchHitView;
import com.schippernaasttilde.collab.worker.domain.error.WorkerError.WorkspaceNotFound;
import com.schippernaasttilde.collab.worker.domain.model.search.SearchText;
import com.schippernaasttilde.collab.worker.domain.service.search.SnippetSanitizer;
import io.vavr.control.Either;
import java.util.List;
import java.util.Set;

public class SearchContentHandler implements SearchContent {

  private final WorkspaceMembers workspaces;
  private final ReadableContainers readable;
  private final SearchIndex index;
  private final SearchMetrics metrics;

  public SearchContentHandler(
      WorkspaceMembers workspaces,
      ReadableContainers readable,
      SearchIndex index,
      SearchMetrics metrics) {
    this.workspaces = workspaces;
    this.readable = readable;
    this.index = index;
    this.metrics = metrics;
  }

  @Override
  public Either<WorkerFailure, Page> search(Search search) {
    if (!workspaces.isMember(search.userId(), search.workspaceId())) {
      return Either.left(WorkerFailures.of(new WorkspaceNotFound()));
    }
    return SearchText.validateThenCreate(search.text())
        .toEither()
        .mapLeft(WorkerFailures::of)
        .map(text -> metrics.measure(() -> search(search, text)));
  }

  private Page search(Search search, SearchText text) {
    var containers = readable.of(search.userId(), search.workspaceId());
    if (search.containerId() != null) {
      containers =
          containers.contains(search.containerId()) ? Set.of(search.containerId()) : Set.of();
    }
    if (containers.isEmpty()) {
      return new Page(List.of(), null);
    }
    var hits =
        index.search(
            new SearchIndex.Query(
                search.workspaceId(),
                containers,
                text.value(),
                search.kind() == null ? null : SearchEntry.Kind.valueOf(search.kind()),
                search.authorId(),
                search.createdBefore(),
                search.createdAfter(),
                search.after(),
                search.limit() + 1));
    var page = hits.subList(0, Math.min(hits.size(), search.limit()));
    return new Page(
        page.stream().map(SearchContentHandler::view).toList(),
        hits.size() > search.limit() ? page.getLast().position() : null);
  }

  private static SearchHitView view(SearchIndex.Hit hit) {
    var it = hit.view();
    return new SearchHitView(
        it.kind(),
        it.id(),
        it.containerId(),
        it.title(),
        hit.rawSnippet() == null ? null : SnippetSanitizer.sanitize(hit.rawSnippet()),
        it.authorId(),
        it.createdAt());
  }
}
