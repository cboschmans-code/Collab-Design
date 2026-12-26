package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.CanvasUpdated;
import com.schippernaasttilde.collab.canvas.DocumentDeleted;
import com.schippernaasttilde.collab.canvas.DocumentShared;
import com.schippernaasttilde.collab.canvas.application.port.out.IntegrationEventPublisher;
import com.schippernaasttilde.collab.canvas.application.port.out.ProjectionInspector;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.GrantRole;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.repository.SnapshotRepository;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import java.time.Clock;
import java.util.Collection;
import java.util.List;

/** Tells the other modules what a document is called and contains. */
public class DocumentAnnouncer {

  private final IntegrationEventPublisher publisher;
  private final SnapshotRepository snapshots;
  private final ProjectionInspector projections;
  private final IdGenerator ids;
  private final Clock clock;

  public DocumentAnnouncer(
      IntegrationEventPublisher publisher,
      SnapshotRepository snapshots,
      ProjectionInspector projections,
      IdGenerator ids,
      Clock clock) {
    this.publisher = publisher;
    this.snapshots = snapshots;
    this.projections = projections;
    this.ids = ids;
    this.clock = clock;
  }

  /** After a change that leaves the content as it was stored. */
  void changed(CanvasDocument document, List<UserId> editors) {
    var text =
        snapshots
            .projection(document.id(), document.snapshotVersion())
            .map(projections::plainText)
            .orElse("");
    changed(document, text, editors);
  }

  void changed(CanvasDocument document, String plainText, List<UserId> editors) {
    publisher.publish(
        new CanvasUpdated(
            ids.next(),
            clock.instant(),
            document.workspaceId().value(),
            document.id().value(),
            document.title().value(),
            document.snapshotVersion(),
            plainText,
            editors.stream().map(UserId::value).toList()));
  }

  void deleted(CanvasDocument document, UserId by) {
    publisher.publish(
        new DocumentDeleted(
            ids.next(),
            clock.instant(),
            document.workspaceId().value(),
            document.id().value(),
            by.value()));
  }

  void shared(CanvasDocument document, UserId by, Collection<UserId> with, GrantRole role) {
    publisher.publish(
        new DocumentShared(
            ids.next(),
            clock.instant(),
            document.workspaceId().value(),
            document.id().value(),
            document.title().value(),
            by.value(),
            with.stream().map(UserId::value).toList(),
            DocumentShared.Role.valueOf(role.name())));
  }
}
