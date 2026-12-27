package com.schippernaasttilde.collab.worker.application.service.notify;

import static org.assertj.core.api.Assertions.assertThat;

import com.schippernaasttilde.collab.worker.application.port.out.notify.NotificationRecord;
import com.schippernaasttilde.collab.worker.application.port.out.notify.NotificationSettingsRecord;
import com.schippernaasttilde.collab.worker.domain.model.notify.NotificationKind;
import com.schippernaasttilde.collab.worker.domain.model.notify.NotificationSettings;
import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Every value in a record differs, so that a swap of two fields shows. */
class NotificationRecordMapperTests {

  @ParameterizedTest
  @EnumSource
  void keepsANotification(NotificationKind kind) {
    var stored =
        new NotificationRecord(
            id(1),
            id(2),
            id(3),
            kind.name(),
            id(4),
            "title",
            "body",
            "/link",
            id(5),
            Instant.ofEpochSecond(6));
    var notification = NotificationRecordMapper.toDomain(stored);
    assertThat(notification)
        .usingRecursiveComparison()
        .withEnumStringComparison()
        .isEqualTo(stored);
    assertThat(NotificationRecordMapper.toRecord(notification)).isEqualTo(stored);
  }

  @Test
  void keepsSettings() {
    var from = LocalTime.of(22, 0);
    var to = LocalTime.of(7, 0);
    var stored = new NotificationSettingsRecord(false, from, to);
    var settings = NotificationSettingsRecordMapper.toDomain(stored);
    assertThat(settings).isEqualTo(NotificationSettings.validateThenCreate(false, from, to).get());
    assertThat(NotificationSettingsRecordMapper.toRecord(settings)).isEqualTo(stored);
  }

  @Test
  void keepsSettingsWithoutQuietHours() {
    var stored = new NotificationSettingsRecord(true, null, null);
    var settings = NotificationSettingsRecordMapper.toDomain(stored);
    assertThat(settings).isEqualTo(NotificationSettings.DEFAULT);
    assertThat(NotificationSettingsRecordMapper.toRecord(settings)).isEqualTo(stored);
  }

  private static UUID id(int number) {
    return new UUID(0, number);
  }
}
