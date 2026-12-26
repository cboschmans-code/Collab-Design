package com.schippernaasttilde.collab.canvas.domain.service;

import com.schippernaasttilde.collab.canvas.domain.model.AutomaticSnapshot;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Which automatic snapshots can go. The latest and the named ones always stay. */
public final class SnapshotRetentionPolicy {

  private static final Duration KEEP_ALL = Duration.ofHours(1);
  private static final Duration KEEP_HOURLY = Duration.ofDays(7);
  private static final Duration KEEP_DAILY = Duration.ofDays(90);

  /** Snapshots that are younger than this never go. */
  public static Instant neverBefore(Instant now) {
    return now.minus(KEEP_ALL);
  }

  private SnapshotRetentionPolicy() {}

  /**
   * @param automatic every automatic snapshot of one document, in any order
   */
  public static List<Long> expendable(
      Collection<AutomaticSnapshot> automatic, long latestVersion, Instant now) {
    var lastOfHour = lastOf(automatic, ChronoUnit.HOURS);
    var lastOfDay = lastOf(automatic, ChronoUnit.DAYS);
    return automatic.stream()
        .filter(it -> it.version() != latestVersion)
        .filter(it -> {
          var age = Duration.between(it.createdAt(), now);
          if (age.compareTo(KEEP_ALL) < 0) {
            return false;
          }
          if (age.compareTo(KEEP_HOURLY) < 0) {
            return !lastOfHour.contains(it.version());
          }
          return age.compareTo(KEEP_DAILY) >= 0 || !lastOfDay.contains(it.version());
        })
        .map(AutomaticSnapshot::version)
        .sorted()
        .toList();
  }

  private static Set<Long> lastOf(Collection<AutomaticSnapshot> snapshots, ChronoUnit unit) {
    return snapshots.stream()
        .collect(
            Collectors.toMap(
                it -> it.createdAt().truncatedTo(unit), AutomaticSnapshot::version, Math::max))
        .values()
        .stream()
        .collect(Collectors.toSet());
  }
}
