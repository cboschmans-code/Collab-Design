package com.schippernaasttilde.collab.worker.application.port.out.search;

import com.schippernaasttilde.collab.worker.application.view.SearchHitView;
import com.schippernaasttilde.collab.worker.application.view.SearchPosition;
import com.schippernaasttilde.collab.worker.domain.model.search.SearchEntry;
import com.schippernaasttilde.collab.worker.domain.model.search.SearchText;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public interface SearchIndex {

  /**
   * @param kind null for every kind; the other filters are optional too
   */
  record Query(
      UUID workspaceId,
      Set<UUID> containers,
      SearchText text,
      SearchEntry.Kind kind,
      UUID authorId,
      Instant createdBefore,
      Instant createdAfter,
      SearchPosition after,
      int limit) {}

  /**
   * @param rawSnippet with the marks of {@code SnippetSanitizer}
   */
  record Hit(SearchHitView view, String rawSnippet, SearchPosition position) {}

  /**
   * Adds the entry, or replaces the content of an older version. Does nothing when the entry, its
   * container or its workspace was removed at or after {@code at}.
   */
  void upsert(SearchEntry entry, Instant at);

  /** Does nothing without an entry, or when it has a newer version. */
  void updateBody(UUID id, String body, long sourceVersion);

  /** Removes the entry, or every entry in that container or workspace, and remembers it. */
  void remove(UUID id, Instant at);

  /** Best match first. */
  List<Hit> search(Query query);
}
