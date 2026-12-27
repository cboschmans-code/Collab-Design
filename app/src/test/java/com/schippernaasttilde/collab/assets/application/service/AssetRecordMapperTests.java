package com.schippernaasttilde.collab.assets.application.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.schippernaasttilde.collab.assets.AssetStatus;
import com.schippernaasttilde.collab.assets.OwnerType;
import com.schippernaasttilde.collab.assets.application.port.out.AssetRecord;
import com.schippernaasttilde.collab.assets.domain.model.OwnerKind;
import com.schippernaasttilde.collab.assets.domain.model.ScanStatus;
import com.schippernaasttilde.collab.assets.domain.model.Status;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class AssetRecordMapperTests {

  /** Every value differs, so that a swap of two fields shows. */
  private static AssetRecord stored(OwnerType owner, AssetStatus status, String scanStatus) {
    return new AssetRecord(
        new UUID(0, 1),
        new UUID(0, 2),
        owner,
        new UUID(0, 3),
        new UUID(0, 4),
        "plan.png",
        "image/png",
        5,
        "a/key",
        status,
        scanStatus,
        List.of("a/key/256.webp"),
        6,
        7,
        "a hash",
        Instant.ofEpochSecond(8),
        Instant.ofEpochSecond(9),
        Instant.ofEpochSecond(10),
        11L);
  }

  /** By name, because a swap in both directions would cancel out. */
  @Test
  void keepsEveryFieldInItsPlace() {
    var stored = stored(OwnerType.CHANNEL, AssetStatus.READY, "CLEAN");
    var asset = AssetRecordMapper.toDomain(stored);
    assertThat(asset.state())
        .usingRecursiveComparison()
        .withEnumStringComparison()
        .isEqualTo(stored);
    assertThat(AssetRecordMapper.toRecord(asset)).isEqualTo(stored);
  }

  @Test
  void keepsWhatIsNotKnownYet() {
    var id = new UUID(0, 1);
    var now = Instant.ofEpochSecond(1);
    var stored =
        new AssetRecord(
            id,
            id,
            OwnerType.USER,
            id,
            id,
            "a.txt",
            "text/plain",
            1,
            "key",
            AssetStatus.PENDING_UPLOAD,
            null,
            List.of(),
            null,
            null,
            null,
            null,
            now,
            now,
            null);
    assertThat(AssetRecordMapper.toRecord(AssetRecordMapper.toDomain(stored))).isEqualTo(stored);
  }

  @ParameterizedTest
  @EnumSource
  void knowsEveryStatus(AssetStatus status) {
    var stored = stored(OwnerType.DOCUMENT, status, "FAILED");
    assertThat(AssetRecordMapper.toRecord(AssetRecordMapper.toDomain(stored))).isEqualTo(stored);
  }

  @Test
  void hasTheSameNamesOnBothSides() {
    assertThat(OwnerType.values())
        .extracting(Enum::name)
        .containsExactly(names(OwnerKind.values()));
    assertThat(AssetStatus.values()).extracting(Enum::name).containsExactly(names(Status.values()));
    for (var it : ScanStatus.values()) {
      var stored = stored(OwnerType.USER, AssetStatus.READY, it.name());
      assertThat(AssetRecordMapper.toDomain(stored).state().scanStatus()).isEqualTo(it);
    }
  }

  private static String[] names(Enum<?>[] values) {
    return java.util.Arrays.stream(values).map(Enum::name).toArray(String[]::new);
  }
}
