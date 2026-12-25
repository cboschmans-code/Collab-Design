package com.schippernaasttilde.collab.assets.domain.service;

import java.util.regex.Pattern;

/**
 * Removes path separators, control characters, and the characters that turn text around, with which
 * "exe.gpj" can be made to look like "jpg.exe".
 */
public final class FileNameSanitizer {

  private static final int MAX_LENGTH = 255;
  private static final Pattern FORBIDDEN =
      Pattern.compile(
          "[/\\\\\\p{Cntrl}\\x{80}-\\x{9F}\\x{200E}\\x{200F}\\x{202A}-\\x{202E}\\x{2066}-\\x{2069}]");

  private FileNameSanitizer() {}

  public static String sanitize(String raw) {
    var name = FORBIDDEN.matcher(raw).replaceAll("").strip();
    if (name.codePointCount(0, name.length()) <= MAX_LENGTH) {
      return name;
    }
    return name.substring(0, name.offsetByCodePoints(0, MAX_LENGTH)).strip();
  }
}
