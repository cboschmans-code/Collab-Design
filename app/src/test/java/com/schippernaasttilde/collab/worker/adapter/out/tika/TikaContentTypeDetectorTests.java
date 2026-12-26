package com.schippernaasttilde.collab.worker.adapter.out.tika;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TikaContentTypeDetectorTests {

  private static final byte[] PNG = HexFormat.of().parseHex("89504e470d0a1a0a0000000d49484452");
  private static final String DOCX =
      "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

  @TempDir Path directory;

  private final TikaContentTypeDetector detector = new TikaContentTypeDetector();

  @Test
  void trustsTheContentOverTheBrowser() throws Exception {
    assertThat(conclusive(PNG, "image/png")).contains("image/png");
    assertThat(conclusive(PNG, "text/plain")).contains("image/png");
    assertThat(conclusive("<!DOCTYPE html><html><body>".getBytes(), "image/png"))
        .contains("text/html");
  }

  @Test
  void keepsOtherNamesForTheSameType() throws Exception {
    var jpeg = HexFormat.of().parseHex("ffd8ffe000104a46494600010100000100010000");
    assertThat(conclusive("%PDF-1.7".getBytes(), "application/x-pdf"))
        .contains("application/x-pdf");
    assertThat(conclusive(jpeg, "image/jpeg; q=1")).contains("image/jpeg; q=1");
  }

  @Test
  void saysNothingWhenTheContentDoesNotTell() throws Exception {
    assertThat(conclusive("just some words".getBytes(), "text/markdown")).isEmpty();
    assertThat(conclusive(new byte[] {1, 2, 3}, "application/x-own")).isEmpty();
    assertThat(conclusive(zip(), DOCX)).isEmpty();
    assertThat(conclusive("<?xml version=\"1.0\"?><a/>".getBytes(), "image/svg+xml")).isEmpty();
  }

  private Optional<String> conclusive(byte[] content, String declared) throws Exception {
    return detector.detect(Files.write(directory.resolve("file"), content), declared).conclusive();
  }

  private static byte[] zip() throws Exception {
    var out = new ByteArrayOutputStream();
    try (var zip = new ZipOutputStream(out)) {
      zip.putNextEntry(new ZipEntry("word/document.xml"));
      zip.write(new byte[10]);
    }
    return out.toByteArray();
  }
}
