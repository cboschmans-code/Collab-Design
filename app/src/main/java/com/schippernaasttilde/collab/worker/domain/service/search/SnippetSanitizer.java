package com.schippernaasttilde.collab.worker.domain.service.search;

import java.util.regex.Pattern;

/**
 * Turns the snippet of the search index into one for clients. The index marks what matched with two
 * characters that nobody types, because the text itself can contain {@code <mark>} too.
 */
public final class SnippetSanitizer {

  public static final char START = '\uE000';
  public static final char STOP = '\uE001';

  private static final int MAX_LENGTH = 200;
  private static final int BEFORE_MATCH = 60;
  private static final Pattern MARK = Pattern.compile("(?i)</?mark>");

  private SnippetSanitizer() {}

  /** At most 200 characters, not counting the marks. */
  public static String sanitize(String raw) {
    var text = withoutMarks(raw).replaceAll("\\s+", " ").strip();
    int length = visible(text, text.length());
    int from = 0;
    if (length > MAX_LENGTH) {
      int match = visible(text, Math.max(0, text.indexOf(START)));
      from = Math.clamp(match - BEFORE_MATCH, 0, length - MAX_LENGTH);
    }
    var snippet = new StringBuilder();
    boolean marked = false;
    boolean open = false;
    int position = 0;
    for (char it : text.toCharArray()) {
      if (it == START || it == STOP) {
        marked = it == START;
        continue;
      }
      if (position >= from && position < from + MAX_LENGTH) {
        if (marked != open) {
          snippet.append(marked ? "<mark>" : "</mark>");
          open = marked;
        }
        snippet.append(it);
      }
      position++;
    }
    return snippet.append(open ? "</mark>" : "").toString();
  }

  /** Until there are none left: taking one out can leave another. */
  private static String withoutMarks(String text) {
    var before = text;
    var after = MARK.matcher(before).replaceAll("");
    while (!after.equals(before)) {
      before = after;
      after = MARK.matcher(before).replaceAll("");
    }
    return after;
  }

  private static int visible(String text, int end) {
    return (int) text.substring(0, end).chars().filter(it -> it != START && it != STOP).count();
  }
}
