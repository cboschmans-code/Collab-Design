package com.schippernaasttilde.collab.worker.domain.service;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Shows the {@code <@userId>} of a message as a name. */
public final class MentionText {

  private static final Pattern MENTION =
      Pattern.compile("<@([0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12})>");
  private static final String UNKNOWN = "someone";

  private MentionText() {}

  public static Set<UUID> mentioned(String text) {
    return MENTION
        .matcher(text)
        .results()
        .map(it -> UUID.fromString(it.group(1)))
        .collect(Collectors.toSet());
  }

  public static String withNames(String text, Map<UUID, String> names) {
    return MENTION
        .matcher(text)
        .replaceAll(it ->
            java.util.regex.Matcher.quoteReplacement(
                "@" + names.getOrDefault(UUID.fromString(it.group(1)), UNKNOWN)));
  }
}
