package com.schippernaasttilde.collab.canvas.adapter.in.web;

import java.io.IOException;
import java.io.UncheckedIOException;
import org.springframework.web.multipart.MultipartFile;

public final class Uploads {

  private Uploads() {}

  /** Null when the part is missing. */
  public static byte[] bytes(MultipartFile file) {
    try {
      return file == null ? null : file.getBytes();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
