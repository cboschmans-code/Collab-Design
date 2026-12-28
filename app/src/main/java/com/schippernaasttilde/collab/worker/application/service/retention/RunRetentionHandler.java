package com.schippernaasttilde.collab.worker.application.service.retention;

import com.schippernaasttilde.collab.worker.application.port.in.retention.RunRetention;
import com.schippernaasttilde.collab.worker.application.port.out.ObjectStore;
import com.schippernaasttilde.collab.worker.application.port.out.WorkerMetrics;
import com.schippernaasttilde.collab.worker.application.port.out.retention.AuditTrail;
import com.schippernaasttilde.collab.worker.application.port.out.retention.ModuleRetention;
import com.schippernaasttilde.collab.worker.application.port.out.retention.OwnRecords;
import com.schippernaasttilde.collab.worker.application.port.out.retention.Workspaces;
import com.schippernaasttilde.collab.worker.domain.service.retention.RetentionSchedule;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** What fails does not stop the rest: the next run tries it again. */
public class RunRetentionHandler implements RunRetention {

  private static final Logger LOG = LoggerFactory.getLogger(RunRetentionHandler.class);

  private final RetentionSchedule schedule;
  private final ModuleRetention modules;
  private final Workspaces workspaces;
  private final OwnRecords own;
  private final ObjectStore objects;
  private final AuditTrail audit;
  private final WorkerMetrics metrics;
  private final Clock clock;

  public RunRetentionHandler(
      RetentionSchedule schedule,
      ModuleRetention modules,
      Workspaces workspaces,
      OwnRecords own,
      ObjectStore objects,
      AuditTrail audit,
      WorkerMetrics metrics,
      Clock clock) {
    this.schedule = schedule;
    this.modules = modules;
    this.workspaces = workspaces;
    this.own = own;
    this.objects = objects;
    this.audit = audit;
    this.metrics = metrics;
    this.clock = clock;
  }

  @Override
  public void runDaily() {
    var now = clock.instant();
    var deleted = schedule.deletedBefore(now);
    // Asks for the legal holds every time: someone may set one while this runs.
    attempt(
        "messages",
        () -> report("messages", modules.purgeMessages(deleted, workspaces.underLegalHold())));
    attempt(
        "files",
        () ->
            report(
                "files",
                modules.purgeFiles(deleted, workspaces.underLegalHold(), objects::delete)));
    attempt(
        "documents",
        () ->
            report(
                "documents",
                modules.purgeDocuments(deleted, workspaces.underLegalHold(), objects::delete)));
    attempt("workspaces", () -> purgeWorkspaces(deleted));
    attempt(
        "notifications",
        () ->
            metrics.purged(
                "notifications", own.deleteNotificationsBefore(schedule.notifiedBefore(now))));
  }

  private void purgeWorkspaces(Instant deletedBefore) {
    for (var id : workspaces.deletedBefore(deletedBefore)) {
      attempt(
          "workspace",
          () -> {
            var counts = modules.purgeWorkspace(id, objects::delete);
            own.deleteWorkspace(id);
            workspaces.purge(id); // last, so that a run that fails before this finds it again
            counts.forEach(metrics::purged);
            metrics.purged("workspaces", 1);
            LOG.info("Purged workspace {}: {}", id, counts);
          });
    }
  }

  private void report(String kind, Map<UUID, Integer> purged) {
    purged.forEach((workspace, count) -> {
      metrics.purged(kind, count);
      LOG.info("Purged {} {} of workspace {}", count, kind, workspace);
      audit.purged(workspace, kind, count);
    });
  }

  @Override
  public void runHourlyCleanup() {
    var now = clock.instant();
    attempt(
        "uploads",
        () -> metrics.purged("uploads", modules.expireStaleUploads(schedule.uploadedBefore(now))));
    attempt(
        "processed-events",
        () ->
            metrics.purged(
                "processed-events",
                own.deleteProcessedEventsBefore(schedule.processedBefore(now))));
    attempt(
        "search-removals",
        () ->
            metrics.purged(
                "search-removals",
                own.deleteSearchRemovalsBefore(schedule.removedFromSearchBefore(now))));
  }

  private void attempt(String part, Runnable work) {
    try {
      metrics.measure(
          "retention-" + part,
          () -> {
            work.run();
            return null;
          });
    } catch (RuntimeException e) {
      LOG.error("Retention of {} failed", part, e);
    }
  }
}
