package com.schippernaasttilde.collab.assets.domain.service;

/** Makes browsers save a file under its own name, and never show it (RFC 6266 and 5987). */
public final class ContentDispositionFormatter {

  private static final String UNESCAPED = "!#$&+-.^_`|~";

  private ContentDispositionFormatter() {}

  public static String attachment(String fileName) {
    var encoded = new StringBuilder();
    for (byte it : fileName.getBytes(java.nio.charset.StandardCharsets.UTF_8)) {
      var c = (char) (it & 0xFF);
      if (c < 0x80 && (Character.isLetterOrDigit(c) || UNESCAPED.indexOf(c) >= 0)) {
        encoded.append(c);
      } else {
        encoded.append("%%%02X".formatted((int) c));
      }
    }
    return "attachment; filename*=UTF-8''" + encoded;
  }
}
