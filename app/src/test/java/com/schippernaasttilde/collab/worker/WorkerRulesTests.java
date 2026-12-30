package com.schippernaasttilde.collab.worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure.SourceObjectMissing;
import com.schippernaasttilde.collab.worker.application.port.in.assetprocessing.ProcessAssetUseCase.ProcessAsset;
import com.schippernaasttilde.collab.worker.application.port.out.ObjectStore;
import com.schippernaasttilde.collab.worker.application.port.out.WorkerMetrics;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.ContentTypeDetector;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.DetectedType;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.JobResultPublisher;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.ProcessedAsset.Outcome;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.ScanVerdict;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.ScratchSpace;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.Thumbnailer;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.Thumbnailer.Size;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.VirusScanner;
import com.schippernaasttilde.collab.worker.application.port.out.retention.AuditTrail;
import com.schippernaasttilde.collab.worker.application.port.out.retention.ModuleRetention;
import com.schippernaasttilde.collab.worker.application.port.out.retention.OwnRecords;
import com.schippernaasttilde.collab.worker.application.port.out.retention.Workspaces;
import com.schippernaasttilde.collab.worker.application.service.assetprocessing.ProcessAssetHandler;
import com.schippernaasttilde.collab.worker.application.service.retention.RunRetentionHandler;
import com.schippernaasttilde.collab.worker.application.service.search.FileIndexing;
import com.schippernaasttilde.collab.worker.domain.service.retention.RetentionSchedule;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WorkerRulesTests {

  private static final Instant NOW = Instant.parse("2026-12-26T01:30:00Z");
  private static final Instant A_MONTH_AGO = NOW.minus(Duration.ofDays(30));

  private final ObjectStore objects = mock();
  private final WorkerMetrics metrics = mock();
  private final VirusScanner scanner = mock();
  private final ContentTypeDetector types = mock();
  private final Thumbnailer thumbnailer = mock();
  private final JobResultPublisher results = mock();
  private final FileIndexing index = mock();
  private final ScratchSpace.Scratch scratch = mock();

  private final ModuleRetention modules = mock();
  private final Workspaces workspaces = mock();
  private final OwnRecords own = mock();
  private final AuditTrail audit = mock();

  private final UUID workspace = UUID.randomUUID();
  private final ProcessAsset file =
      new ProcessAsset(
          workspace,
          UUID.randomUUID(),
          UUID.randomUUID(),
          "the/key",
          "image/png",
          ProcessAsset.Owner.CHANNEL,
          "plan.png",
          UUID.randomUUID(),
          NOW);

  private final ProcessAssetHandler assets =
      new ProcessAssetHandler(
          objects, () -> scratch, scanner, types, thumbnailer, results, index, metrics);
  private final RunRetentionHandler retention =
      new RunRetentionHandler(
          new RetentionSchedule(Duration.ofDays(30), Duration.ofDays(90)),
          modules,
          workspaces,
          own,
          objects,
          audit,
          metrics,
          Clock.fixed(NOW, ZoneOffset.UTC));

  @BeforeEach
  void prepare() {
    when(metrics.measure(any(), any())).thenAnswer(it -> it.<Supplier<Object>>getArgument(1).get());
    when(scratch.file(any())).thenAnswer(it -> Path.of(it.<String>getArgument(0)));
    when(objects.download(any(), any())).thenReturn(Optional.of("abc"));
  }

  @Test
  void reportsAnInfectionBeforeItDeletesTheFile() {
    when(scanner.scan(any())).thenReturn(ScanVerdict.INFECTED);

    assertThat(assets.handle(file).isRight()).isTrue();

    var order = inOrder(results, objects);
    order.verify(results).publish(argThat(it -> it.outcome() == Outcome.INFECTED));
    order.verify(objects).delete(List.of("the/key"));
    verifyNoInteractions(types, thumbnailer, index);
    verify(scratch).close();
  }

  @Test
  void neverCallsAFileCleanWithoutAScan() {
    when(scanner.scan(any())).thenThrow(new IllegalStateException("no answer"));
    assertThatThrownBy(() -> assets.handle(file)).hasMessage("no answer");
    verifyNoInteractions(results);
    verify(scratch).close();

    when(objects.download(any(), any())).thenReturn(Optional.empty());
    assertThat(assets.handle(file).getLeft()).isEqualTo(new SourceObjectMissing("the/key"));
    verifyNoInteractions(results);
  }

  @Test
  void leavesHugeImagesAlone() {
    when(scanner.scan(any())).thenReturn(ScanVerdict.CLEAN);
    when(types.detect(any(), any()))
        .thenReturn(new DetectedType("image/png", Optional.of("image/png")));
    when(thumbnailer.sizeOf(any())).thenReturn(Optional.of(new Size(50_001, 1_000)));

    assets.handle(file);

    verify(thumbnailer, never()).shrink(any(), org.mockito.ArgumentMatchers.anyInt(), any());
    verify(results)
        .publish(
            argThat(it ->
                it.outcome() == Outcome.CLEAN
                    && it.thumbnailKeys().isEmpty()
                    && it.size().isPresent()));
  }

  @Test
  void aModuleThatFailsDoesNotStopTheOthers() {
    var held = Set.of(UUID.randomUUID());
    when(workspaces.underLegalHold()).thenReturn(held);
    when(modules.purgeMessages(A_MONTH_AGO, held)).thenThrow(new IllegalStateException("no"));
    when(modules.purgeFiles(eq(A_MONTH_AGO), eq(held), any())).thenReturn(Map.of(workspace, 3));
    when(modules.purgeDocuments(eq(A_MONTH_AGO), eq(held), any())).thenReturn(Map.of());

    retention.runDaily();

    verify(audit).purged(workspace, "files", 3);
    verify(own).deleteNotificationsBefore(NOW.minus(Duration.ofDays(90)));
  }

  @Test
  void purgesNothingWhenItCannotAskForLegalHolds() {
    when(workspaces.underLegalHold()).thenThrow(new IllegalStateException("no"));
    retention.runDaily();
    verify(modules, never()).purgeMessages(any(), any());
    verify(modules, never()).purgeFiles(any(), any(), any());
    verify(modules, never()).purgeDocuments(any(), any(), any());
  }

  @Test
  void forgetsAWorkspaceOnlyWhenItIsEmpty() {
    var broken = UUID.randomUUID();
    when(workspaces.deletedBefore(A_MONTH_AGO)).thenReturn(List.of(broken, workspace));
    when(modules.purgeWorkspace(eq(workspace), any())).thenReturn(Map.of("messages", 2));
    doThrow(new IllegalStateException("no")).when(modules).purgeWorkspace(eq(broken), any());

    retention.runDaily();

    verify(workspaces, never()).purge(broken);
    var order = inOrder(modules, own, workspaces);
    order.verify(modules).purgeWorkspace(eq(workspace), any());
    order.verify(own).deleteWorkspace(workspace);
    order.verify(workspaces).purge(workspace);
  }

  @Test
  void refusesToKeepNothing() {
    assertThatThrownBy(() -> new RetentionSchedule(Duration.ZERO, Duration.ofDays(90)))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
