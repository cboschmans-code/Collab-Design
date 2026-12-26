package com.schippernaasttilde.collab.worker.domain.service.search;

/** The text that goes into the index. */
public final class SearchTextBuilder {

  private static final int MAX_BYTES = 100 * 1024;

  private SearchTextBuilder() {}

  /** Without zero characters, which PostgreSQL refuses, and not longer than 100 KB. */
  public static String build(String text) {
    var clean = text.replace("\0", "");
    if (clean.length() <= MAX_BYTES / 3) { // a char takes at most 3 bytes
      return clean;
    }
    int bytes = 0;
    int end = 0;
    while (end < clean.length()) {
      int character = clean.codePointAt(end);
      bytes += character < 0x80 ? 1 : character < 0x800 ? 2 : character < 0x10000 ? 3 : 4;
      if (bytes > MAX_BYTES) {
        break;
      }
      end += Character.charCount(character);
    }
    return clean.substring(0, end);
  }
}
