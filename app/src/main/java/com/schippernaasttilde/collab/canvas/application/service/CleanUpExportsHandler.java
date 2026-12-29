package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.in.CleanUpExports;
import com.schippernaasttilde.collab.canvas.application.port.out.ExportQueries;
import com.schippernaasttilde.collab.canvas.application.port.out.ObjectStore;
import java.time.Clock;
import java.util.List;
import java.util.Objects;

public class CleanUpExportsHandler implements CleanUpExports {

  private static final int BATCH = 500;

  private final ExportQueries queries;
  private final ExportOutcomes outcomes;
  private final ObjectStore store;
  private final ExportPolicy policy;
  private final Clock clock;

  public CleanUpExportsHandler(
      ExportQueries queries,
      ExportOutcomes outcomes,
      ObjectStore store,
      ExportPolicy policy,
      Clock clock) {
    this.queries = queries;
    this.outcomes = outcomes;
    this.store = store;
    this.policy = policy;
    this.clock = clock;
  }

  @Override
  public void failStuck() {
    queries
        .requestedBefore(clock.instant().minus(policy.timeout()), BATCH)
        .forEach(it -> outcomes.fail(it, "No answer from the worker"));
  }

  /** Files first: the other way round, a crash leaves files that nobody finds again. */
  @Override
  public void deleteExpired() {
    List<ExportQueries.Expired> batch;
    do {
      batch = queries.createdBefore(clock.instant().minus(policy.keepFor()), BATCH);
      var keys =
          batch.stream().map(ExportQueries.Expired::objectKey).filter(Objects::nonNull).toList();
      if (!keys.isEmpty()) {
        store.deleteExports(keys);
      }
      queries.delete(batch.stream().map(ExportQueries.Expired::id).toList());
    } while (batch.size() == BATCH);
  }
}
