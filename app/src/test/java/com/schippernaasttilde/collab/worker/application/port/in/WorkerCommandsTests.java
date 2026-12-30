package com.schippernaasttilde.collab.worker.application.port.in;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure.InvalidField;
import com.schippernaasttilde.collab.worker.application.port.in.assetprocessing.ProcessAssetUseCase.ProcessAsset;
import com.schippernaasttilde.collab.worker.application.port.in.canvasrender.RenderExportUseCase.RenderExport;
import com.schippernaasttilde.collab.worker.application.port.in.notify.AddBrowserUseCase.AddBrowser;
import com.schippernaasttilde.collab.worker.application.port.in.notify.MarkNotificationsReadUseCase.MarkNotificationsRead;
import com.schippernaasttilde.collab.worker.application.port.in.notify.NotifyAboutCommentUseCase.NotifyAboutComment;
import com.schippernaasttilde.collab.worker.application.port.in.notify.NotifyAboutMessageUseCase.NotifyAboutMessage;
import com.schippernaasttilde.collab.worker.application.port.in.notify.NotifyAboutSharedDocumentUseCase.NotifyAboutSharedDocument;
import com.schippernaasttilde.collab.worker.application.port.in.notify.RemoveBrowserUseCase.RemoveBrowser;
import com.schippernaasttilde.collab.worker.application.port.in.push.DeliverPushUseCase.DeliverPush;
import com.schippernaasttilde.collab.worker.application.port.in.search.IndexDocumentUseCase.IndexDocument;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

/** Commands check whether everything is there. What is valid is for the domain. */
class WorkerCommandsTests {

  private static final Instant NOW = Instant.parse("2026-12-30T10:00:00Z");
  private static final List<String> BLANK = Arrays.asList(null, "", " ");
  private static final List<UUID> WITH_A_GAP = Arrays.asList(UUID.randomUUID(), null);

  private final UUID a = UUID.randomUUID();
  private final UUID b = UUID.randomUUID();
  private final UUID c = UUID.randomUUID();
  private final UUID d = UUID.randomUUID();
  private final UUID e = UUID.randomUUID();
  private final UUID f = UUID.randomUUID();

  @Test
  void aBrowserHasAnAddressAndKeys() {
    for (var blank : BLANK) {
      refuses(
          AddBrowser.validateThenCreate(a, blank, "key", "auth", null),
          InvalidField.PUSH_SUBSCRIPTION);
      refuses(
          AddBrowser.validateThenCreate(a, "https://x", blank, blank, null),
          InvalidField.PUSH_SUBSCRIPTION);
      refuses(() -> new AddBrowser(a, "https://x", "key", blank, null));
      refuses(RemoveBrowser.validateThenCreate(a, blank), InvalidField.PUSH_SUBSCRIPTION);
      refuses(() -> new RemoveBrowser(a, blank));
    }
    assertThat(AddBrowser.validateThenCreate(a, "https://x", "key", "auth", null).get())
        .isEqualTo(new AddBrowser(a, "https://x", "key", "auth", null));
  }

  /** Who has the address and the keys can send pushes to that browser. */
  @Test
  void commandsDoNotShowSecrets() {
    assertThat(new AddBrowser(a, "s3cret", "s3cret", "s3cret", null).toString())
        .doesNotContain("s3cret");
    assertThat(new RemoveBrowser(a, "s3cret").toString()).doesNotContain("s3cret");
  }

  @Test
  void readNotificationsHaveIds() {
    refuses(MarkNotificationsRead.validateThenCreate(a, WITH_A_GAP), InvalidField.NOTIFICATIONS);
    refuses(MarkNotificationsRead.validateThenCreate(a, null), InvalidField.NOTIFICATIONS);
    refuses(() -> new MarkNotificationsRead(a, null));
    assertThat(MarkNotificationsRead.validateThenCreate(a, List.of(b, c, b)).get().ids())
        .containsExactlyInAnyOrder(b, c);
  }

  @Test
  void anEventTellsWhomItIsFor() {
    refuses(
        NotifyAboutMessage.validateThenCreate(
            a, NOW, b, c, d, null, e, "hi", WITH_A_GAP, WITH_A_GAP),
        InvalidField.MENTIONED,
        InvalidField.AUDIENCE);
    refuses(() -> new NotifyAboutMessage(a, NOW, b, c, d, null, e, "hi", Set.of(), null));
    refuses(
        NotifyAboutSharedDocument.validateThenCreate(a, NOW, b, c, " ", d, null),
        InvalidField.TITLE,
        InvalidField.AUDIENCE);
    refuses(
        NotifyAboutComment.validateThenCreate(a, NOW, b, c, "", d, e, "hi", null, null),
        InvalidField.TITLE,
        InvalidField.MENTIONED,
        InvalidField.AUDIENCE);
    assertThat(
            NotifyAboutMessage.validateThenCreate(
                    a, NOW, b, c, d, e, f, "", List.of(a), List.of(a, b))
                .get())
        .as("a message with only files, all values in their place")
        .isEqualTo(new NotifyAboutMessage(a, NOW, b, c, d, e, f, "", Set.of(a), Set.of(a, b)));
    assertThat(
            NotifyAboutComment.validateThenCreate(
                    a, NOW, b, c, "Plan", d, e, "hi", List.of(f), List.of(f, a))
                .get())
        .isEqualTo(
            new NotifyAboutComment(a, NOW, b, c, "Plan", d, e, "hi", Set.of(f), Set.of(f, a)));
  }

  @Test
  void aPushHasATitleAndALinkButMaybeNoText() {
    refuses(
        DeliverPush.validateThenCreate(a, b, c, true, " ", "", null, NOW),
        InvalidField.TITLE,
        InvalidField.LINK);
    assertThat(DeliverPush.validateThenCreate(a, b, c, true, "title", "", "/link", NOW).get())
        .isEqualTo(new DeliverPush(a, b, c, true, "title", "", "/link", NOW));
  }

  @Test
  void aCanvasHasATitleButMaybeNoText() {
    refuses(IndexDocument.validateThenCreate(a, b, " ", "text", NOW), InvalidField.TITLE);
    assertThat(IndexDocument.validateThenCreate(a, b, "Plan", "", NOW).get())
        .isEqualTo(new IndexDocument(a, b, "Plan", "", NOW));
  }

  @Test
  void aFileHasAKeyAndAName() {
    var owner = ProcessAsset.Owner.CHANNEL;
    refuses(
        ProcessAsset.validateThenCreate(a, b, c, " ", "image/png", owner, null, null, NOW),
        InvalidField.OBJECT_KEY,
        InvalidField.FILE_NAME);
    assertThat(ProcessAsset.validateThenCreate(a, b, c, "key", "type", owner, "name", d, NOW).get())
        .isEqualTo(new ProcessAsset(a, b, c, "key", "type", owner, "name", d, NOW));
  }

  @Test
  void anExportHasAPageOrTakesTheFirst() {
    var png = RenderExport.Format.PNG;
    refuses(RenderExport.validateThenCreate(a, b, c, 1, png, " ", 2, d), InvalidField.PAGE);
    refuses(() -> new RenderExport(a, b, c, 1, png, "", 2, d));
    for (var page : Arrays.asList("page", null)) {
      assertThat(RenderExport.validateThenCreate(a, b, c, 1, png, page, 2, d).get())
          .isEqualTo(new RenderExport(a, b, c, 1, png, page, 2, d));
    }
  }

  private static void refuses(Validation<Seq<InvalidField>, ?> command, InvalidField... fields) {
    assertThat(command.isInvalid()).isTrue();
    assertThat(command.getError()).containsExactly(fields);
  }

  private static void refuses(ThrowingCallable making) {
    assertThatIllegalArgumentException().isThrownBy(making);
  }
}
