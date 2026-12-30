package com.schippernaasttilde.collab.assets.application.port.in;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import com.schippernaasttilde.collab.assets.OwnerType;
import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure.InvalidField;
import com.schippernaasttilde.collab.assets.application.port.in.RecordProcessingResultUseCase.RecordProcessingResult;
import com.schippernaasttilde.collab.assets.application.port.in.RequestUploadUseCase.RequestUpload;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Commands check whether everything is there. Limits and allowed characters are for the domain. */
class AssetCommandsTests {

  private final UUID ada = UUID.randomUUID();
  private final UUID workspace = UUID.randomUUID();
  private final UUID channel = UUID.randomUUID();
  private final UUID asset = UUID.randomUUID();

  @Test
  void anUploadHasANameAndAType() {
    for (var blank : Arrays.asList(null, "", " ")) {
      refuses(upload(blank, "text/plain", 5), InvalidField.FILE_NAME);
      refuses(upload("a.txt", blank, 5), InvalidField.CONTENT_TYPE);
      refuses(upload(blank, blank, 5), InvalidField.FILE_NAME, InvalidField.CONTENT_TYPE);
      assertThatIllegalArgumentException()
          .isThrownBy(() ->
              new RequestUpload(
                  ada, workspace, OwnerType.CHANNEL, channel, blank, "text/plain", 5));
    }
    assertThat(upload("/", "nope", 0).isValid()).as("rules of the domain").isTrue();
    assertThat(upload("a.txt", "text/plain", 5).get())
        .isEqualTo(
            new RequestUpload(
                ada, workspace, OwnerType.CHANNEL, channel, "a.txt", "text/plain", 5));
  }

  @Test
  void aResultHasAStatusAndRealKeys() {
    refuses(result(" ", null), InvalidField.SCAN_STATUS, InvalidField.THUMBNAIL_KEYS);
    for (var wrong : List.of(List.of(" "), Arrays.asList("a", null))) {
      refuses(result("CLEAN", wrong), InvalidField.THUMBNAIL_KEYS);
      assertThatIllegalArgumentException()
          .isThrownBy(
              () -> new RecordProcessingResult(asset, "CLEAN", wrong, null, null, null, null));
    }
    assertThat(result("FAILED", List.of()).isValid()).as("no thumbnails").isTrue();

    var keys = new ArrayList<>(List.of("a", "b"));
    var valid =
        RecordProcessingResult.validateThenCreate(asset, "CLEAN", keys, 4, 3, "abc", "image/png")
            .get();
    keys.clear();
    assertThat(valid)
        .isEqualTo(
            new RecordProcessingResult(
                asset, "CLEAN", List.of("a", "b"), 4, 3, "abc", "image/png"));
  }

  private Validation<Seq<InvalidField>, RequestUpload> upload(
      String fileName, String contentType, long size) {
    return RequestUpload.validateThenCreate(
        ada, workspace, OwnerType.CHANNEL, channel, fileName, contentType, size);
  }

  private Validation<Seq<InvalidField>, RecordProcessingResult> result(
      String status, List<String> keys) {
    return RecordProcessingResult.validateThenCreate(asset, status, keys, null, null, null, null);
  }

  private static void refuses(
      Validation<? extends Seq<InvalidField>, ?> command, InvalidField... fields) {
    assertThat(command.isInvalid()).isTrue();
    assertThat(command.getError()).containsExactly(fields);
  }
}
