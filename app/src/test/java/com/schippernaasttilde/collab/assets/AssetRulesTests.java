package com.schippernaasttilde.collab.assets;

import static org.assertj.core.api.Assertions.assertThat;

import com.schippernaasttilde.collab.assets.domain.error.AssetError.AssetNotReady;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.IllegalTransition;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.InvalidInput.InvalidContentType;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.InvalidInput.InvalidFileName;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.InvalidInput.InvalidFileSize;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.QuotaExceeded;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.ThumbnailNotFound;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.UploadIncomplete;
import com.schippernaasttilde.collab.assets.domain.model.Asset;
import com.schippernaasttilde.collab.assets.domain.model.AssetId;
import com.schippernaasttilde.collab.assets.domain.model.ObjectKey;
import com.schippernaasttilde.collab.assets.domain.model.Owner;
import com.schippernaasttilde.collab.assets.domain.model.OwnerKind;
import com.schippernaasttilde.collab.assets.domain.model.ProcessingResult;
import com.schippernaasttilde.collab.assets.domain.model.ScanStatus;
import com.schippernaasttilde.collab.assets.domain.model.Status;
import com.schippernaasttilde.collab.assets.domain.model.UserId;
import com.schippernaasttilde.collab.assets.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.assets.domain.service.ContentDispositionFormatter;
import com.schippernaasttilde.collab.assets.domain.service.FileNameSanitizer;
import com.schippernaasttilde.collab.assets.domain.service.QuotaPolicy;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

class AssetRulesTests {

  private static final Instant NOW = Instant.parse("2027-01-04T09:00:00Z");
  private static final ObjectKey COPY = new ObjectKey("w/a/copy");

  private final AssetId id = new AssetId(UUID.randomUUID());
  private final UserId ada = new UserId(UUID.randomUUID());

  @Test
  void reportsEveryInvalidFieldTogether() {
    var asset =
        Asset.validateThenCreate(id, workspace(), channel(), ada, "//..", "picture", 101, 100, NOW);

    assertThat(asset.getError())
        .containsExactly(
            new InvalidFileName(), new InvalidContentType(), new InvalidFileSize(101, 100));
  }

  @Test
  void goesFromUploadToReady() {
    var asset = pending();
    assertThat(asset.confirmUpload(11, COPY, NOW).getLeft()).isEqualTo(new UploadIncomplete(id));
    assertThat(asset.status()).isEqualTo(Status.PENDING_UPLOAD);

    assertThat(asset.confirmUpload(10, COPY, NOW).isRight()).isTrue();
    assertThat(asset.objectKey()).isEqualTo(COPY);
    assertThat(asset.requireDownloadable().getLeft())
        .isEqualTo(new AssetNotReady(id, Status.SCANNING));

    asset.applyProcessingResult(result(ScanStatus.CLEAN, "image/png"), NOW);
    assertThat(asset.isDownloadable()).isTrue();
    assertThat(asset.state().contentType()).isEqualTo("image/png");
    assertThat(asset.thumbnail(256).get()).isEqualTo("w/a/256.webp");
    assertThat(asset.thumbnail(1024).getLeft()).isEqualTo(new ThumbnailNotFound(id));

    asset.applyProcessingResult(result(ScanStatus.INFECTED, null), NOW);
    assertThat(asset.status()).as("a second result changes nothing").isEqualTo(Status.READY);
  }

  @Test
  void doesNotTrustATypeThatTheContentContradicts() {
    var asset = in(Status.SCANNING);
    asset.applyProcessingResult(result(ScanStatus.CLEAN, "text/html"), NOW);
    assertThat(asset.state().contentType()).isEqualTo("application/octet-stream");

    var unclear = in(Status.SCANNING);
    unclear.applyProcessingResult(result(ScanStatus.CLEAN, null), NOW);
    assertThat(unclear.state().contentType()).isEqualTo("image/png");
  }

  @ParameterizedTest
  @EnumSource(Status.class)
  void allowsOnlyTheTransitionsOfTheStateTable(Status from) {
    assertThat(in(from).confirmUpload(10, COPY, NOW).isRight())
        .isEqualTo(from == Status.PENDING_UPLOAD);
    assertThat(in(from).expireUpload(NOW).isRight()).isEqualTo(from == Status.PENDING_UPLOAD);
    assertThat(in(from).failScan(NOW).isRight()).isEqualTo(from == Status.SCANNING);
    assertThat(in(from).delete(ada, NOW).isRight())
        .isEqualTo(List.of(Status.READY, Status.FAILED, Status.QUARANTINED).contains(from));
  }

  @Test
  void staysTheSameAfterAnIllegalTransition() {
    var asset = in(Status.SCANNING);
    var before = asset.state();

    assertThat(asset.delete(ada, NOW).getLeft())
        .isEqualTo(new IllegalTransition(id, Status.SCANNING, Status.DELETED));
    assertThat(asset.state()).isEqualTo(before);
    assertThat(asset.drainEvents()).isEmpty();
  }

  @Test
  void sanitisesFileNames() {
    assertThat(FileNameSanitizer.sanitize("../a\\b\r\n\u0000.txt ")).isEqualTo("..ab.txt");
    assertThat(FileNameSanitizer.sanitize("photo\u202Egpj.exe")).isEqualTo("photogpj.exe");
    assertThat(FileNameSanitizer.sanitize("Überblick 👩‍💻.pdf")).isEqualTo("Überblick 👩‍💻.pdf");
    var emoji = FileNameSanitizer.sanitize("😀".repeat(300));
    assertThat(emoji.codePointCount(0, emoji.length())).isEqualTo(255);
  }

  @ParameterizedTest
  @ValueSource(strings = {"a\"b.txt", "a;b=c.txt", "a%b.txt", "a\r\nX: y", "naïve (1).txt"})
  void encodesFileNamesInTheHeader(String name) {
    var header = ContentDispositionFormatter.attachment(name);

    assertThat(header).matches("attachment; filename\\*=UTF-8''[A-Za-z0-9!#$&+.^_`|~%-]+");
    var encoded = header.substring(header.indexOf("''") + 2).replace("+", "%2B");
    assertThat(java.net.URLDecoder.decode(encoded, java.nio.charset.StandardCharsets.UTF_8))
        .isEqualTo(name);
  }

  @Test
  void keepsAWorkspaceWithinItsQuota() {
    var quota = new QuotaPolicy(100);

    assertThat(quota.mayAdd(90, 10).isRight()).isTrue();
    assertThat(quota.mayAdd(90, 11).getLeft()).isEqualTo(new QuotaExceeded(100));
    assertThat(quota.mayAdd(150, 1).isLeft()).isTrue();
  }

  private Asset pending() {
    return Asset.validateThenCreate(
            id, workspace(), channel(), ada, "a.png", "IMAGE/PNG; x=y", 10, 100, NOW)
        .get();
  }

  private Asset in(Status status) {
    var it = pending().state();
    return Asset.restore(
        new Asset.State(
            it.id(),
            it.workspaceId(),
            it.ownerType(),
            it.ownerId(),
            it.uploadedBy(),
            it.fileName(),
            it.contentType(),
            it.sizeBytes(),
            it.objectKey(),
            status,
            null,
            List.of(),
            null,
            null,
            null,
            null,
            NOW,
            NOW,
            1L));
  }

  private static ProcessingResult result(ScanStatus status, String detected) {
    return new ProcessingResult(status, List.of("w/a/256.webp"), 4, 3, "abc", detected);
  }

  private static WorkspaceId workspace() {
    return new WorkspaceId(UUID.randomUUID());
  }

  private static Owner channel() {
    return new Owner(OwnerKind.CHANNEL, UUID.randomUUID());
  }
}
