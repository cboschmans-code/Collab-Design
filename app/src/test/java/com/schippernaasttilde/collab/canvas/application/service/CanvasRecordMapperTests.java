package com.schippernaasttilde.collab.canvas.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.schippernaasttilde.collab.canvas.application.port.out.CommentRecord;
import com.schippernaasttilde.collab.canvas.application.port.out.CommentThreadRecord;
import com.schippernaasttilde.collab.canvas.application.port.out.DocumentRecord;
import com.schippernaasttilde.collab.canvas.application.port.out.ExportRecord;
import com.schippernaasttilde.collab.canvas.application.port.out.GrantRecord;
import com.schippernaasttilde.collab.canvas.application.port.out.SnapshotRecord;
import com.schippernaasttilde.collab.canvas.application.port.out.WorkspaceMembership;
import com.schippernaasttilde.collab.canvas.application.view.ExportView;
import com.schippernaasttilde.collab.canvas.application.view.GrantView;
import com.schippernaasttilde.collab.canvas.domain.model.ExportFormat;
import com.schippernaasttilde.collab.canvas.domain.model.ExportStatus;
import com.schippernaasttilde.collab.canvas.domain.model.GrantRole;
import com.schippernaasttilde.collab.canvas.domain.model.GrantSubject;
import com.schippernaasttilde.collab.canvas.domain.model.ProjectionStatus;
import com.schippernaasttilde.collab.canvas.domain.model.SnapshotContent;
import com.schippernaasttilde.collab.canvas.domain.model.SnapshotKind;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceRole;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Every value in a record differs, so that a swap of two fields shows. */
class CanvasRecordMapperTests {

  @ParameterizedTest
  @EnumSource
  void keepsADocument(ProjectionStatus status) {
    var stored =
        new DocumentRecord(
            id(1),
            id(2),
            "Plan",
            id(3),
            Set.of(
                new GrantRecord(
                    GrantView.SubjectType.USER, id(4), GrantView.Role.EDITOR, id(5), at(6)),
                new GrantRecord(
                    GrantView.SubjectType.CHANNEL, id(7), GrantView.Role.VIEWER, id(8), at(9)),
                new GrantRecord(
                    GrantView.SubjectType.WORKSPACE, id(2), GrantView.Role.VIEWER, id(10), at(11))),
            12,
            13,
            status.name(),
            at(14),
            "thumbnail",
            at(15),
            at(16),
            at(17),
            18L);
    var document = DocumentRecordMapper.toDomain(stored);
    assertThat(document.state())
        .usingRecursiveComparison()
        .withEnumStringComparison()
        .isEqualTo(stored);
    assertThat(DocumentRecordMapper.toRecord(document)).isEqualTo(stored);
  }

  @Test
  void keepsWhatANewDocumentDoesNotHave() {
    var stored =
        new DocumentRecord(
            id(1), id(2), "Plan", id(3), Set.of(), 0, 0, "OK", at(4), null, null, at(5), at(6),
            null);
    assertThat(DocumentRecordMapper.toRecord(DocumentRecordMapper.toDomain(stored)))
        .isEqualTo(stored);
  }

  @Test
  void keepsAThread() {
    var stored =
        new CommentThreadRecord(
            id(1),
            id(2),
            id(3),
            "page",
            "node",
            4.5,
            6.5,
            id(7),
            at(8),
            at(9),
            id(10),
            List.of(
                new CommentRecord(id(11), id(12), "First", at(13), at(14), at(15)),
                new CommentRecord(id(16), id(17), "Second", at(18), null, null)));
    var thread = CommentThreadRecordMapper.toDomain(stored);
    assertThat(thread.id().value()).isEqualTo(id(1));
    assertThat(thread.workspaceId().value()).isEqualTo(id(2));
    assertThat(thread.documentId().value()).isEqualTo(id(3));
    assertThat(thread.page().value()).isEqualTo("page");
    assertThat(thread.anchor().nodeId()).isEqualTo("node");
    assertThat(thread.anchor().x()).isEqualTo(4.5);
    assertThat(thread.anchor().y()).isEqualTo(6.5);
    assertThat(thread.startedBy().value()).isEqualTo(id(7));
    assertThat(thread.createdAt()).isEqualTo(at(8));
    assertThat(thread.resolvedAt()).isEqualTo(at(9));
    assertThat(thread.resolvedBy().value()).isEqualTo(id(10));
    var comment = thread.comments().getFirst();
    assertThat(comment.id().value()).isEqualTo(id(11));
    assertThat(comment.author().value()).isEqualTo(id(12));
    assertThat(comment.body().value()).isEqualTo("First");
    assertThat(comment.createdAt()).isEqualTo(at(13));
    assertThat(comment.editedAt()).isEqualTo(at(14));
    assertThat(comment.deletedAt()).isEqualTo(at(15));
    assertThat(CommentThreadRecordMapper.toRecord(thread)).isEqualTo(stored);
  }

  @Test
  void keepsAnOpenThreadOnThePage() {
    var stored =
        new CommentThreadRecord(
            id(1), id(2), id(3), "page", null, 4, 5, id(6), at(7), null, null, List.of());
    assertThat(CommentThreadRecordMapper.toRecord(CommentThreadRecordMapper.toDomain(stored)))
        .isEqualTo(stored);
  }

  @Test
  void keepsAnExport() {
    var stored =
        new ExportRecord(
            id(1),
            id(2),
            id(3),
            4,
            ExportView.Format.PDF,
            "page",
            id(5),
            at(6),
            ExportView.Status.FAILED,
            "key",
            "error");
    var export = ExportRecordMapper.toDomain(stored);
    assertThat(export.id().value()).isEqualTo(id(1));
    assertThat(export.workspaceId().value()).isEqualTo(id(2));
    assertThat(export.documentId().value()).isEqualTo(id(3));
    assertThat(export.snapshotVersion()).isEqualTo(4);
    assertThat(export.format()).isEqualTo(ExportFormat.PDF);
    assertThat(export.page().value()).isEqualTo("page");
    assertThat(export.requestedBy().value()).isEqualTo(id(5));
    assertThat(export.createdAt()).isEqualTo(at(6));
    assertThat(export.status()).isEqualTo(ExportStatus.FAILED);
    assertThat(export.objectKey()).isEqualTo("key");
    assertThat(export.error()).isEqualTo("error");
    assertThat(ExportRecordMapper.toRecord(export)).isEqualTo(stored);
  }

  @Test
  void keepsWhatANewExportDoesNotHave() {
    var stored =
        new ExportRecord(
            id(1),
            id(2),
            id(3),
            4,
            ExportView.Format.PNG,
            null,
            id(5),
            at(6),
            ExportView.Status.REQUESTED,
            null,
            null);
    assertThat(ExportRecordMapper.toRecord(ExportRecordMapper.toDomain(stored))).isEqualTo(stored);
  }

  @Test
  void readsASnapshot() {
    var named =
        SnapshotRecordMapper.toDomain(
            new SnapshotRecord(id(1), 2, "NAMED", "Final", id(3), List.of(id(4), id(5)), 6, at(7)));
    assertThat(named.documentId().value()).isEqualTo(id(1));
    assertThat(named.version()).isEqualTo(2);
    assertThat(named.kind()).isEqualTo(SnapshotKind.NAMED);
    assertThat(named.name().value()).isEqualTo("Final");
    assertThat(named.namedBy().value()).isEqualTo(id(3));
    assertThat(named.editors()).containsExactly(new UserId(id(4)), new UserId(id(5)));
    assertThat(named.stateBytes()).isEqualTo(6);
    assertThat(named.createdAt()).isEqualTo(at(7));

    var automatic =
        SnapshotRecordMapper.toDomain(
            new SnapshotRecord(id(1), 2, "AUTO", null, null, List.of(), 6, at(7)));
    assertThat(automatic.name()).isNull();
    assertThat(automatic.namedBy()).isNull();
  }

  @Test
  void storesTheContentWithoutCopyingTheState() {
    var state = new byte[] {1, 2};
    var stored =
        SnapshotRecordMapper.toRecord(
            new SnapshotContent(state, "{}", 3, List.of(new UserId(id(4))), "13.6", "5-0"));
    assertThat(stored.state()).isSameAs(state);
    assertThat(stored.projection()).isEqualTo("{}");
    assertThat(stored.schemaVersion()).isEqualTo(3);
    assertThat(stored.editorIds()).containsExactly(id(4));
    assertThat(stored.yjsVersion()).isEqualTo("13.6");
    assertThat(stored.streamId()).isEqualTo("5-0");
  }

  @Test
  void hasTheSameEnumsOnBothSides() {
    assertThat(names(GrantSubject.Type.values())).isEqualTo(names(GrantView.SubjectType.values()));
    assertThat(names(GrantRole.values())).isEqualTo(names(GrantView.Role.values()));
    assertThat(names(ExportFormat.values())).isEqualTo(names(ExportView.Format.values()));
    assertThat(names(ExportStatus.values())).isEqualTo(names(ExportView.Status.values()));
    assertThat(names(WorkspaceRole.values())).isEqualTo(names(WorkspaceMembership.Role.values()));
    assertThat(names(com.schippernaasttilde.collab.auth.WorkspaceRole.values()))
        .isEqualTo(names(WorkspaceMembership.Role.values()));
  }

  private static List<String> names(Enum<?>[] values) {
    return Arrays.stream(values).map(Enum::name).toList();
  }

  private static UUID id(int value) {
    return new UUID(0, value);
  }

  private static Instant at(int second) {
    return Instant.ofEpochSecond(second);
  }
}
