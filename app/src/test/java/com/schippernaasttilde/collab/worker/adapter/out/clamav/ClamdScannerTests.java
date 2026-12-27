package com.schippernaasttilde.collab.worker.adapter.out.clamav;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.schippernaasttilde.collab.shared.domain.DependencyUnavailable;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.ScanVerdict;
import com.schippernaasttilde.collab.worker.config.WorkerProperties;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

/** A file is only clean when clamd says so, in so many words. */
@Timeout(20)
class ClamdScannerTests {

  @TempDir Path directory;

  @Test
  void understandsBothAnswers() throws Exception {
    assertThat(scan("stream: OK\0")).isEqualTo(ScanVerdict.CLEAN);
    assertThat(scan("stream: Eicar-Test FOUND\0")).isEqualTo(ScanVerdict.INFECTED);
  }

  @Test
  void neverTakesAnythingElseForClean() {
    assertThatThrownBy(() -> scan("INSTREAM size limit exceeded. ERROR\0"))
        .isInstanceOf(DependencyUnavailable.class)
        .rootCause()
        .hasMessageContaining("size limit exceeded");
    assertThatThrownBy(() -> scan("")).isInstanceOf(DependencyUnavailable.class);
    assertThatThrownBy(() -> scan(null)).as("silence").isInstanceOf(DependencyUnavailable.class);
  }

  @Test
  void waitsForItToStart() throws Exception {
    int port;
    try (var socket = new ServerSocket(0)) {
      port = socket.getLocalPort();
    }
    var later = port;
    var scanned =
        java.util.concurrent.CompletableFuture.supplyAsync(() -> {
          try {
            return scanner(later, 10).scan(file());
          } catch (Exception e) {
            throw new IllegalStateException(e);
          }
        });
    Thread.sleep(500);
    try (var server = new ServerSocket(port)) {
      answer(server, "stream: OK\0");
      assertThat(scanned.get()).isEqualTo(ScanVerdict.CLEAN);
    }
  }

  @Test
  void failsWhenNobodyListens() throws Exception {
    int port;
    try (var socket = new ServerSocket(0)) {
      port = socket.getLocalPort();
    }
    var closed = port;
    assertThatThrownBy(() -> scanner(closed, 1).scan(file()))
        .isInstanceOf(DependencyUnavailable.class);
  }

  /**
   * @param answer null to say nothing and leave the connection open
   */
  private ScanVerdict scan(String answer) throws Exception {
    try (var server = new ServerSocket(0)) {
      answer(server, answer);
      return scanner(server.getLocalPort(), 1).scan(file());
    }
  }

  private static void answer(ServerSocket server, String answer) {
    Thread.startVirtualThread(() -> {
      try (var client = server.accept()) {
        var in = client.getInputStream();
        in.readNBytes("zINSTREAM\0".length());
        for (int size = size(in.readNBytes(4)); size > 0; size = size(in.readNBytes(4))) {
          in.readNBytes(size);
        }
        if (answer == null) {
          Thread.sleep(Duration.ofSeconds(10));
        } else {
          client.getOutputStream().write(answer.getBytes());
        }
      } catch (Exception e) {
        // The test sees that the scan failed.
      }
    });
  }

  private static int size(byte[] bytes) {
    return java.nio.ByteBuffer.wrap(bytes).getInt();
  }

  private Path file() throws Exception {
    return Files.write(directory.resolve("file"), new byte[200_000]);
  }

  private static ClamdScanner scanner(int port, int seconds) {
    var clamd = new WorkerProperties.Clamd("localhost", port, Duration.ofSeconds(seconds));
    return new ClamdScanner(new WorkerProperties(null, clamd, null, null, null));
  }
}
