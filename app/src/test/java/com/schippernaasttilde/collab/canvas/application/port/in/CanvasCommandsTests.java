package com.schippernaasttilde.collab.canvas.application.port.in;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.InvalidField;
import com.schippernaasttilde.collab.canvas.application.port.in.CompleteExportUseCase.CompleteExport;
import com.schippernaasttilde.collab.canvas.application.port.in.CreateDocumentUseCase.CreateDocument;
import com.schippernaasttilde.collab.canvas.application.port.in.EditCommentUseCase.EditComment;
import com.schippernaasttilde.collab.canvas.application.port.in.FailExportUseCase.FailExport;
import com.schippernaasttilde.collab.canvas.application.port.in.NameVersionUseCase.NameVersion;
import com.schippernaasttilde.collab.canvas.application.port.in.RecordThumbnailUseCase.RecordThumbnail;
import com.schippernaasttilde.collab.canvas.application.port.in.RenameDocumentUseCase.RenameDocument;
import com.schippernaasttilde.collab.canvas.application.port.in.ReplaceGrantsUseCase.NewGrant;
import com.schippernaasttilde.collab.canvas.application.port.in.ReplaceGrantsUseCase.ReplaceGrants;
import com.schippernaasttilde.collab.canvas.application.port.in.ReplyToThreadUseCase.ReplyToThread;
import com.schippernaasttilde.collab.canvas.application.port.in.RequestExportUseCase.RequestExport;
import com.schippernaasttilde.collab.canvas.application.port.in.SaveStateUseCase.SaveState;
import com.schippernaasttilde.collab.canvas.application.port.in.StartThreadUseCase.StartThread;
import com.schippernaasttilde.collab.canvas.application.port.in.StoreSnapshotUseCase.StoreSnapshot;
import com.schippernaasttilde.collab.canvas.application.view.ExportView;
import com.schippernaasttilde.collab.canvas.application.view.GrantView.Role;
import com.schippernaasttilde.collab.canvas.application.view.GrantView.SubjectType;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

/** Commands check whether everything is there. Limits and allowed characters are for the domain. */
class CanvasCommandsTests {

  private static final byte[] STATE = {0, 0};

  private final UUID ada = UUID.randomUUID();
  private final UUID grace = UUID.randomUUID();
  private final UUID target = UUID.randomUUID();
  private final List<UUID> withNull = Arrays.asList(grace, null);

  @Test
  void namesAndTextsAreThere() {
    for (var blank : Arrays.asList(null, "", " ")) {
      refuses(CreateDocument.validateThenCreate(ada, target, blank), InvalidField.TITLE);
      refuses(RenameDocument.validateThenCreate(ada, target, blank), InvalidField.TITLE);
      refuses(NameVersion.validateThenCreate(ada, target, blank), InvalidField.VERSION_NAME);
      refuses(ReplyToThread.validateThenCreate(ada, target, blank), InvalidField.COMMENT);
      refuses(EditComment.validateThenCreate(ada, target, target, blank), InvalidField.COMMENT);
      refuses(CompleteExport.validateThenCreate(target, blank), InvalidField.OBJECT_KEY);
      refuses(FailExport.validateThenCreate(target, blank), InvalidField.REASON);
      refuses(RecordThumbnail.validateThenCreate(target, 1, blank), InvalidField.OBJECT_KEY);
    }
    assertThat(CreateDocument.validateThenCreate(ada, target, "x".repeat(500)).isValid())
        .as("a rule of the domain")
        .isTrue();
    assertThat(EditComment.validateThenCreate(ada, target, grace, "Hi").get())
        .isEqualTo(new EditComment(ada, target, grace, "Hi"));
  }

  @Test
  void aThreadReportsEverythingThatIsWrong() {
    refuses(thread(" ", " ", null), InvalidField.PAGE, InvalidField.ANCHOR, InvalidField.COMMENT);
    assertThat(thread("page", null, "Hi").isValid()).as("a point on the page").isTrue();
    assertThat(thread("page", "node", "Hi").get())
        .isEqualTo(new StartThread(ada, target, "page", "node", 1, 2, "Hi"));
  }

  @Test
  void anExportMayLeaveOutThePage() {
    assertThat(export(null).isValid()).isTrue();
    assertThat(export("page").get().pageId()).isEqualTo("page");
    refuses(export(" "), InvalidField.PAGE);
  }

  @Test
  void nobodyIsInTheGrantsTwice() {
    var viewer = new NewGrant(SubjectType.USER, grace, Role.VIEWER);
    var editor = new NewGrant(SubjectType.USER, grace, Role.EDITOR);
    var channel = new NewGrant(SubjectType.CHANNEL, grace, Role.VIEWER);
    var everyone = new NewGrant(SubjectType.WORKSPACE, null, Role.VIEWER);
    var everyoneById = new NewGrant(SubjectType.WORKSPACE, target, Role.EDITOR);

    assertThat(grants(List.of()).isValid()).isTrue();
    assertThat(grants(List.of(viewer, channel, everyone)).get().grants())
        .containsExactly(viewer, channel, everyone);
    for (var wrong :
        List.of(
            List.of(viewer, viewer),
            List.of(viewer, editor),
            List.of(everyone, everyoneById),
            List.of(new NewGrant(SubjectType.USER, null, Role.VIEWER)),
            List.of(new NewGrant(null, grace, Role.VIEWER)),
            List.of(new NewGrant(SubjectType.USER, grace, null)),
            Arrays.asList(viewer, null))) {
      refuses(grants(wrong), InvalidField.GRANTS);
      refuses(() -> new ReplaceGrants(ada, target, wrong));
    }
    refuses(grants(null), InvalidField.GRANTS);
  }

  @Test
  void aSnapshotReportsEverythingThatIsWrong() {
    refuses(
        snapshot(new byte[0], withNull, " ", null),
        InvalidField.STATE,
        InvalidField.EDITOR_IDS,
        InvalidField.YJS_VERSION,
        InvalidField.STREAM_ID);
    refuses(snapshot(null, List.of(), "13.6", "1-1"), InvalidField.STATE);
    var stored = snapshot(STATE, List.of(grace, ada, grace), "13.6", "1-1").get();
    assertThat(stored.editorIds()).containsExactly(grace, ada);
    assertThat(stored.state()).as("not copied").isSameAs(STATE);

    refuses(
        SaveState.validateThenCreate(ada, target, 0, null, null, ""),
        InvalidField.STATE,
        InvalidField.YJS_VERSION);
    assertThat(SaveState.validateThenCreate(ada, target, 0, STATE, null, "13.6").get().state())
        .isSameAs(STATE);
  }

  /** Anyone can call the constructor of a record. */
  @Test
  void constructorsRefuseWhatValidationRefuses() {
    refuses(() -> new CreateDocument(ada, target, " "));
    refuses(() -> new RenameDocument(ada, target, null));
    refuses(() -> new NameVersion(ada, target, ""));
    refuses(() -> new ReplyToThread(ada, target, ""));
    refuses(() -> new EditComment(ada, target, target, ""));
    refuses(() -> new CompleteExport(target, null));
    refuses(() -> new FailExport(target, ""));
    refuses(() -> new RecordThumbnail(target, 1, ""));
    refuses(() -> new StartThread(ada, target, "", null, 1, 1, "Hi"));
    refuses(() -> new StartThread(ada, target, "page", "", 1, 1, "Hi"));
    refuses(() -> new StartThread(ada, target, "page", null, 1, 1, ""));
    refuses(() -> new RequestExport(ada, target, ExportView.Format.PNG, "", 1));
    refuses(() -> new ReplaceGrants(ada, target, null));
    refuses(() -> new StoreSnapshot(target, 0, new byte[0], null, Set.of(), "13.6", "1-1"));
    refuses(() -> new StoreSnapshot(target, 0, STATE, null, null, "13.6", "1-1"));
    refuses(() -> new StoreSnapshot(target, 0, STATE, null, Set.of(), "", "1-1"));
    refuses(() -> new StoreSnapshot(target, 0, STATE, null, Set.of(), "13.6", ""));
    refuses(() -> new SaveState(ada, target, 0, null, null, "13.6"));
    refuses(() -> new SaveState(ada, target, 0, STATE, null, null));
  }

  private static void refuses(ThrowingCallable call) {
    assertThatIllegalArgumentException().isThrownBy(call);
  }

  private static void refuses(Validation<Seq<InvalidField>, ?> command, InvalidField... expected) {
    assertThat(command.getError()).containsExactly(expected);
  }

  private Validation<Seq<InvalidField>, StartThread> thread(String page, String node, String body) {
    return StartThread.validateThenCreate(ada, target, page, node, 1, 2, body);
  }

  private Validation<Seq<InvalidField>, RequestExport> export(String page) {
    return RequestExport.validateThenCreate(ada, target, ExportView.Format.PNG, page, 1);
  }

  private Validation<Seq<InvalidField>, ReplaceGrants> grants(List<NewGrant> grants) {
    return ReplaceGrants.validateThenCreate(ada, target, grants);
  }

  private Validation<Seq<InvalidField>, StoreSnapshot> snapshot(
      byte[] state, Collection<UUID> editors, String yjsVersion, String streamId) {
    return StoreSnapshot.validateThenCreate(target, 0, state, null, editors, yjsVersion, streamId);
  }
}
