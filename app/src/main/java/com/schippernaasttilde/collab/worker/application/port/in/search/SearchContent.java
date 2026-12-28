package com.schippernaasttilde.collab.worker.application.port.in.search;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure;
import com.schippernaasttilde.collab.worker.application.view.SearchHitView;
import com.schippernaasttilde.collab.worker.application.view.SearchPosition;
import io.vavr.control.Either;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@UseCase
public interface SearchContent {

  /**
   * @param kind MESSAGE, DOCUMENT, FILE or null for all of them
   * @param containerId null for everywhere
   * @param authorId null for everyone
   * @param after null for the first page
   */
  record Search(
      UUID userId,
      UUID workspaceId,
      String text,
      String kind,
      UUID containerId,
      UUID authorId,
      Instant createdBefore,
      Instant createdAfter,
      SearchPosition after,
      int limit) {}

  /**
   * @param next null on the last page
   */
  record Page(List<SearchHitView> items, SearchPosition next) {}

  Either<WorkerFailure, Page> search(Search search);
}
