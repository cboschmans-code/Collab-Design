package com.schippernaasttilde.collab.canvas.domain.factory;

import static org.assertj.core.api.Assertions.assertThat;

import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.CommentAnchor;
import com.schippernaasttilde.collab.canvas.domain.model.CommentBody;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.model.ExportFormat;
import com.schippernaasttilde.collab.canvas.domain.model.ExportStatus;
import com.schippernaasttilde.collab.canvas.domain.model.PageId;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What the factories add to the factory methods of the domain: ids, the time and settings. */
class CanvasFactoryTests {

  private static final Instant NOW = Instant.parse("2026-12-28T10:00:00Z");
  private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

  private long lastId;

  @Test
  void createsADocument() {
    var state = document().state();

    assertThat(state.id()).isEqualTo(id(1));
    assertThat(state.title()).isEqualTo("Plan");
    assertThat(state.createdAt()).isEqualTo(NOW);
  }

  @Test
  void copiesADocumentForItsNewOwner() {
    var original = document();

    var copy = new CanvasDocumentFactory(this::nextId, CLOCK).copy(original, new UserId(id(13)));

    assertThat(copy.id()).isEqualTo(new DocumentId(id(2)));
    assertThat(copy.owner()).isEqualTo(new UserId(id(13)));
    assertThat(copy.workspaceId()).isEqualTo(original.workspaceId());
  }

  @Test
  void requestsAnExport() {
    var state =
        new CanvasExportFactory(this::nextId, CLOCK)
            .request(document(), ExportFormat.PDF, null, new UserId(id(13)))
            .state();

    assertThat(state.id()).isEqualTo(id(2));
    assertThat(state.documentId()).isEqualTo(id(1));
    assertThat(state.status()).isEqualTo(ExportStatus.REQUESTED);
    assertThat(state.createdAt()).isEqualTo(NOW);
  }

  @Test
  void startsAThreadWithItsFirstComment() {
    var state =
        new CommentThreadFactory(this::nextId, CLOCK)
            .start(
                document(),
                new PageId("page-1"),
                new CommentAnchor(null, 1, 2),
                new UserId(id(13)),
                new CommentBody("Nice"))
            .state();

    assertThat(state.id()).isEqualTo(id(2));
    assertThat(state.createdAt()).isEqualTo(NOW);
    assertThat(state.comments())
        .singleElement()
        .satisfies(it -> {
          assertThat(it.id()).isEqualTo(id(3));
          assertThat(it.body()).isEqualTo("Nice");
          assertThat(it.createdAt()).isEqualTo(NOW);
        });
  }

  private CanvasDocument document() {
    return new CanvasDocumentFactory(this::nextId, CLOCK)
        .create(new WorkspaceId(id(11)), "Plan", new UserId(id(12)))
        .get();
  }

  private UUID nextId() {
    return id(++lastId);
  }

  private static UUID id(long number) {
    return new UUID(0, number);
  }
}
