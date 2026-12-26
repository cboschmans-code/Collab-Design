package com.schippernaasttilde.collab.worker.domain.service.notify;

import com.schippernaasttilde.collab.worker.domain.model.notify.NotificationKind;
import com.schippernaasttilde.collab.worker.domain.model.notify.NotificationSettings;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** Whether to push, and what it says. */
public final class PushPolicy {

  /** Later, a push would be about something the user has probably seen. */
  private static final Duration TOO_LATE = Duration.ofHours(1);

  private PushPolicy() {}

  /**
   * @param timezone of the user
   */
  public static boolean mayPush(NotificationSettings settings, String timezone, Instant now) {
    return settings.pushEnabled()
        && settings.quietHours().stream()
            .noneMatch(it -> it.contains(LocalTime.ofInstant(now, zone(timezone))));
  }

  private static ZoneId zone(String id) {
    try {
      return ZoneId.of(id);
    } catch (DateTimeException e) {
      return ZoneOffset.UTC;
    }
  }

  public static boolean isTooLate(Instant requestedAt, Instant now) {
    return requestedAt.plus(TOO_LATE).isBefore(now);
  }

  /**
   * It shows on lock screens, so it has no message text, names of people or document titles.
   *
   * @param channel null for a DM or a document
   */
  public static String title(NotificationKind kind, String channel) {
    return switch (kind) {
      case DM -> "New direct message";
      case DOC_SHARED -> "A canvas was shared with you";
      case MENTION, THREAD_REPLY ->
          channel == null ? "New comment in a canvas" : "New message in #" + channel;
    };
  }
}
