package com.schippernaasttilde.collab.worker.adapter.in.web;

import com.schippernaasttilde.collab.shared.security.CurrentUser;
import com.schippernaasttilde.collab.shared.web.Cursors;
import com.schippernaasttilde.collab.worker.application.port.in.search.SearchContent;
import com.schippernaasttilde.collab.worker.application.view.SearchHitView;
import com.schippernaasttilde.collab.worker.application.view.SearchPosition;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("app")
class SearchController implements com.schippernaasttilde.contracts.worker.api.SearchApi {

  private final SearchContent content;

  SearchController(SearchContent content) {
    this.content = content;
  }

  @Override
  public ResponseEntity<com.schippernaasttilde.contracts.worker.model.SearchPage> search(
      UUID workspaceId,
      String q,
      com.schippernaasttilde.contracts.worker.model.SearchKind kind,
      UUID containerId,
      UUID authorId,
      Instant before,
      Instant after,
      String cursor,
      Integer limit) {
    var position =
        cursor == null
            ? null
            : Cursors.decode(
                cursor,
                3,
                it ->
                    new SearchPosition(
                        new BigDecimal(it.get(0)),
                        Instant.parse(it.get(1)),
                        UUID.fromString(it.get(2))));
    var page =
        content
            .search(
                new SearchContent.Search(
                    CurrentUser.get().id(),
                    workspaceId,
                    q,
                    kind == null ? null : kind.name(),
                    containerId,
                    authorId,
                    before,
                    after,
                    position,
                    limit))
            .getOrElseThrow(WorkerProblems::exception);
    var next = page.next();
    return ResponseEntity.ok(
        new com.schippernaasttilde.contracts.worker.model.SearchPage(
                page.items().stream().map(SearchController::hit).toList())
            .nextCursor(
                next == null
                    ? null
                    : Cursors.encode(
                        next.rank().toPlainString(),
                        next.createdAt().toString(),
                        next.id().toString())));
  }

  private static com.schippernaasttilde.contracts.worker.model.SearchHit hit(SearchHitView it) {
    return new com.schippernaasttilde.contracts.worker.model.SearchHit(
            com.schippernaasttilde.contracts.worker.model.SearchKind.valueOf(it.kind()),
            it.id(),
            it.containerId(),
            it.createdAt())
        .title(it.title())
        .snippet(it.snippet())
        .authorId(it.authorId());
  }
}
