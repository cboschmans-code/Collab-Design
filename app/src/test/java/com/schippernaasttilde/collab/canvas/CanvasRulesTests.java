package com.schippernaasttilde.collab.canvas;

import static org.assertj.core.api.Assertions.assertThat;

import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.OwnerAccessFixed;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.TooManyGrants;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.SnapshotError.StaleBaseVersion;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.SnapshotError.StateTooLarge;
import com.schippernaasttilde.collab.canvas.domain.model.AccessLevel;
import com.schippernaasttilde.collab.canvas.domain.model.AutomaticSnapshot;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasExport;
import com.schippernaasttilde.collab.canvas.domain.model.ChannelId;
import com.schippernaasttilde.collab.canvas.domain.model.CommentAnchor;
import com.schippernaasttilde.collab.canvas.domain.model.CommentBody;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentTitle;
import com.schippernaasttilde.collab.canvas.domain.model.ExportFormat;
import com.schippernaasttilde.collab.canvas.domain.model.ExportId;
import com.schippernaasttilde.collab.canvas.domain.model.ExportStatus;
import com.schippernaasttilde.collab.canvas.domain.model.Grant;
import com.schippernaasttilde.collab.canvas.domain.model.GrantRole;
import com.schippernaasttilde.collab.canvas.domain.model.GrantSubject;
import com.schippernaasttilde.collab.canvas.domain.model.ProjectionStatus;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceRole;
import com.schippernaasttilde.collab.canvas.domain.service.AccessResolver;
import com.schippernaasttilde.collab.canvas.domain.service.SnapshotRetentionPolicy;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class CanvasRulesTests {

  private static final Instant NOW = Instant.parse("2026-12-26T12:30:00Z");

  private final WorkspaceId workspace = new WorkspaceId(UUID.randomUUID());
  private final UserId ada = new UserId(UUID.randomUUID());
  private final UserId grace = new UserId(UUID.randomUUID());
  private final ChannelId channel = new ChannelId(UUID.randomUUID());

  @ParameterizedTest
  @CsvSource({
    // grant to, its role, role in the workspace, in the channel, expected
    "NOBODY,    VIEWER, MEMBER, true,  NONE",
    "NOBODY,    VIEWER, ADMIN,  true,  NONE",
    "NOBODY,    VIEWER, OWNER,  false, VIEW",
    "USER,      VIEWER, MEMBER, false, VIEW",
    "USER,      EDITOR, MEMBER, false, EDIT",
    "USER,      EDITOR, GUEST,  false, EDIT",
    "USER,      EDITOR, OWNER,  false, EDIT",
    "USER,      EDITOR,       , false, NONE",
    "CHANNEL,   EDITOR, MEMBER, true,  EDIT",
    "CHANNEL,   EDITOR, MEMBER, false, NONE",
    "CHANNEL,   EDITOR, GUEST,  true,  NONE",
    "WORKSPACE, VIEWER, MEMBER, false, VIEW",
    "WORKSPACE, VIEWER, OWNER,  false, VIEW",
    "WORKSPACE, EDITOR, GUEST,  false, NONE",
    "WORKSPACE, EDITOR,       , false, NONE",
  })
  void combinesWhatGivesAccess(
      String to, GrantRole granted, WorkspaceRole role, boolean joined, AccessLevel expected) {
    var document = document();
    if (!to.equals("NOBODY")) {
      share(document, Map.of(subject(to), granted));
    }
    Set<ChannelId> channels = joined ? Set.of(channel) : Set.of();
    assertThat(AccessResolver.resolve(document, grace, role, channels)).isEqualTo(expected);
  }

  private GrantSubject subject(String type) {
    return switch (type) {
      case "USER" -> GrantSubject.user(grace);
      case "CHANNEL" -> new GrantSubject(GrantSubject.Type.CHANNEL, channel.value());
      default -> new GrantSubject(GrantSubject.Type.WORKSPACE, workspace.value());
    };
  }

  @Test
  void theBestGrantCounts() {
    var document = document();
    share(
        document,
        Map.of(
            subject("USER"), GrantRole.VIEWER,
            subject("CHANNEL"), GrantRole.EDITOR,
            subject("WORKSPACE"), GrantRole.VIEWER));
    assertThat(AccessResolver.resolve(document, grace, WorkspaceRole.MEMBER, Set.of(channel)))
        .isEqualTo(AccessLevel.EDIT);
  }

  @Test
  void ownersEditUntilTheyLeaveOrDeleteIt() {
    var document = document();
    assertThat(AccessResolver.resolve(document, ada, WorkspaceRole.MEMBER, Set.of()))
        .isEqualTo(AccessLevel.EDIT);
    assertThat(AccessResolver.resolve(document, ada, null, Set.of())).isEqualTo(AccessLevel.NONE);
    assertThat(AccessResolver.canManage(document, ada, null)).isFalse();
    assertThat(AccessResolver.canManage(document, grace, WorkspaceRole.MEMBER)).isFalse();
    assertThat(AccessResolver.canManage(document, grace, WorkspaceRole.ADMIN)).isTrue();
    document.delete(NOW);
    assertThat(AccessResolver.resolve(document, ada, WorkspaceRole.OWNER, Set.of()))
        .isEqualTo(AccessLevel.NONE);
  }

  @ParameterizedTest
  @CsvSource({
    "EDITOR, MEMBER, true",
    "EDITOR, GUEST,  false",
    "EDITOR,       , false",
    "VIEWER, MEMBER, false",
    "VIEWER, OWNER,  true",
    "VIEWER, ADMIN,  true",
  })
  void editorsShareButGuestsDoNot(GrantRole granted, WorkspaceRole role, boolean expected) {
    var document = document();
    share(document, Map.of(subject("USER"), granted));
    var access = AccessResolver.resolve(document, grace, role, Set.of());
    assertThat(AccessResolver.canShare(document, grace, role, access)).isEqualTo(expected);
  }

  @Test
  void keepsWhoGaveAGrantThatStaysTheSame() {
    var document = document();
    share(document, Map.of(subject("USER"), GrantRole.VIEWER));
    var later = NOW.plusSeconds(60);
    document.replaceGrants(
        Map.of(subject("USER"), GrantRole.VIEWER, subject("CHANNEL"), GrantRole.EDITOR),
        10,
        grace,
        later);
    assertThat(document.grants())
        .containsExactlyInAnyOrder(
            new Grant(subject("USER"), GrantRole.VIEWER, ada, NOW),
            new Grant(subject("CHANNEL"), GrantRole.EDITOR, grace, later));
  }

  @Test
  void refusesGrantsForTheOwnerAndTooMany() {
    var document = document();
    var forOwner = Map.of(GrantSubject.user(ada), GrantRole.VIEWER);
    assertThat(document.replaceGrants(forOwner, 10, ada, NOW).getLeft())
        .isInstanceOf(OwnerAccessFixed.class);
    var many = new HashMap<GrantSubject, GrantRole>();
    for (int i = 0; i < 11; i++) {
      many.put(GrantSubject.user(new UserId(UUID.randomUUID())), GrantRole.VIEWER);
    }
    assertThat(document.replaceGrants(many, 10, ada, NOW).getLeft())
        .isEqualTo(new TooManyGrants(10));
    assertThat(document.grants()).isEmpty();
  }

  @Test
  void theOldOwnerBecomesAnEditor() {
    var document = document();
    share(document, Map.of(GrantSubject.user(grace), GrantRole.VIEWER));
    assertThat(document.transferOwnership(grace, 1, NOW).isRight()).isTrue();
    assertThat(document.owner()).isEqualTo(grace);
    assertThat(document.grants())
        .containsExactly(new Grant(GrantSubject.user(ada), GrantRole.EDITOR, grace, NOW));
  }

  @Test
  void forgetsOnlyWhatWasSharedBeforeSomeoneLeft() {
    var document = document();
    share(document, Map.of(GrantSubject.user(grace), GrantRole.VIEWER));
    assertThat(document.forget(grace, NOW.minusSeconds(1))).isFalse();
    assertThat(document.forget(grace, NOW)).isTrue();
    assertThat(document.grants()).isEmpty();
  }

  @Test
  void aSnapshotMustBuildOnTheLatest() {
    var document = document();
    assertThat(document.recordSnapshot(0, 5, ProjectionStatus.OK, NOW).get()).isEqualTo(1);
    assertThat(document.recordSnapshot(0, 5, ProjectionStatus.OK, NOW).getLeft())
        .isEqualTo(new StaleBaseVersion(1));

    assertThat(document.checkSnapshot(1, 10, 10).isRight()).isTrue();
    assertThat(document.checkSnapshot(0, 10, 10).getLeft()).isEqualTo(new StaleBaseVersion(1));
    assertThat(document.checkSnapshot(0, 11, 10).getLeft()).isEqualTo(new StateTooLarge(11, 10));
  }

  @Test
  void checksTitles() {
    assertThat(DocumentTitle.validateThenCreate("  Road map ").get().value()).isEqualTo("Road map");
    for (var bad : List.of("", "  ", "x".repeat(121), "a\u0000", "\ud800")) {
      assertThat(DocumentTitle.validateThenCreate(bad).isInvalid()).isTrue();
    }
    assertThat(DocumentTitle.validateThenCreate(null).isInvalid()).isTrue();
    assertThat(DocumentTitle.validateThenCreate("😀".repeat(120)).isValid()).isTrue();
    assertThat(new DocumentTitle("Plan").forCopy().value()).isEqualTo("Plan (copy)");
    assertThat(new DocumentTitle("😀".repeat(120)).forCopy().value())
        .isEqualTo("😀".repeat(113) + " (copy)");
  }

  @Test
  void keepsFewerSnapshotsAsTheyGetOlder() {
    var snapshots = new ArrayList<AutomaticSnapshot>();
    snapshots.add(new AutomaticSnapshot(1, NOW.minus(Duration.ofDays(91))));
    // Three on one day, a month ago.
    snapshots.add(at(2, "2026-11-20T08:00:00Z"));
    snapshots.add(at(3, "2026-11-20T08:30:00Z"));
    snapshots.add(at(4, "2026-11-20T23:00:00Z"));
    snapshots.add(at(5, "2026-11-21T00:00:00Z"));
    // Three in one hour, yesterday, and one in the next.
    snapshots.add(at(6, "2026-12-25T10:00:00Z"));
    snapshots.add(at(7, "2026-12-25T10:59:00Z"));
    snapshots.add(at(8, "2026-12-25T11:00:00Z"));
    // In the last hour.
    snapshots.add(at(9, "2026-12-26T11:31:00Z"));
    snapshots.add(at(10, "2026-12-26T11:32:00Z"));

    assertThat(SnapshotRetentionPolicy.expendable(snapshots, 10, NOW))
        .containsExactly(1L, 2L, 3L, 6L);
    assertThat(SnapshotRetentionPolicy.expendable(snapshots, 1, NOW))
        .as("the latest always stays")
        .containsExactly(2L, 3L, 6L);
  }

  @Test
  void onlyTheFirstOutcomeOfAnExportCounts() {
    var export = export();
    export.fail("too slow");
    export.complete("late.png");
    assertThat(export.status()).isEqualTo(ExportStatus.FAILED);
    assertThat(export.objectKey()).as("so that it gets deleted").isEqualTo("late.png");

    var other = export();
    other.complete("a.png");
    other.complete("b.png");
    other.fail("no");
    assertThat(other.status()).isEqualTo(ExportStatus.COMPLETED);
    assertThat(other.objectKey()).isEqualTo("a.png");
  }

  private CanvasExport export() {
    return CanvasExport.request(
        new ExportId(UUID.randomUUID()), document(), ExportFormat.PNG, null, ada, NOW);
  }

  @Test
  void findsMentions() {
    var body = new CommentBody("<@" + ada.value() + "> and <@" + grace.value() + ">, not <@x>");
    assertThat(body.mentioned()).containsExactlyInAnyOrder(ada, grace);
  }

  @Test
  void checksComments() {
    assertThat(CommentBody.validateThenCreate(" hi ").get().value()).isEqualTo("hi");
    assertThat(CommentBody.validateThenCreate("x".repeat(5000)).isValid()).isTrue();
    for (var bad : List.of("", " ", "x".repeat(5001), "\u0000")) {
      assertThat(CommentBody.validateThenCreate(bad).isInvalid()).isTrue();
    }
    assertThat(CommentAnchor.validateThenCreate(null, 1, -2).isValid()).isTrue();
    assertThat(CommentAnchor.validateThenCreate("", 1, 1).isInvalid()).isTrue();
    assertThat(CommentAnchor.validateThenCreate(null, Double.NaN, 1).isInvalid()).isTrue();
    assertThat(CommentAnchor.validateThenCreate("n", 1, Double.POSITIVE_INFINITY).isInvalid())
        .isTrue();
  }

  private static AutomaticSnapshot at(long version, String time) {
    return new AutomaticSnapshot(version, Instant.parse(time));
  }

  private void share(CanvasDocument document, Map<GrantSubject, GrantRole> grants) {
    assertThat(document.replaceGrants(grants, 10, ada, NOW).isRight()).isTrue();
  }

  private CanvasDocument document() {
    return CanvasDocument.validateThenCreate(
            new DocumentId(UUID.randomUUID()), workspace, "Plan", ada, NOW)
        .get();
  }
}
