package com.schippernaasttilde.collab.worker.adapter.out.clamav;

import com.schippernaasttilde.collab.shared.domain.DependencyUnavailable;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.ScanVerdict;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.VirusScanner;
import com.schippernaasttilde.collab.worker.config.WorkerProperties;
import com.schippernaasttilde.collab.worker.config.WorkerProperties.Clamd;
import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Sends the file to clamd in chunks, with its INSTREAM command. */
@Component
@Profile("worker")
class ClamdScanner implements VirusScanner {

  private static final int CONNECT_TIMEOUT_MS = 5_000;
  private static final int CONNECT_AGAIN_MS = 1_000;
  private static final int CHUNK_BYTES = 64 * 1024;
  private static final int MAX_REPLY_BYTES = 4 * 1024;

  private final Clamd clamd;

  ClamdScanner(WorkerProperties properties) {
    clamd = properties.clamd();
  }

  @Override
  public ScanVerdict scan(Path file) {
    try (var socket = connect()) {
      // Also ends a write that hangs, which a socket timeout does not.
      var deadline =
          CompletableFuture.runAsync(
              () -> close(socket),
              CompletableFuture.delayedExecutor(clamd.timeout().toMillis(), TimeUnit.MILLISECONDS));
      try {
        return verdict(ask(socket, file));
      } finally {
        deadline.cancel(false);
      }
    } catch (IOException e) {
      throw new DependencyUnavailable("ClamAV", e);
    }
  }

  /** Waits while clamd starts: it loads its signatures first, which outlasts most retries. */
  private Socket connect() throws IOException {
    var giveUp = System.nanoTime() + clamd.timeout().toNanos();
    while (true) {
      var socket = new Socket();
      try {
        socket.connect(new InetSocketAddress(clamd.host(), clamd.port()), CONNECT_TIMEOUT_MS);
        return socket;
      } catch (IOException e) {
        close(socket);
        if (System.nanoTime() > giveUp) {
          throw e;
        }
        pause();
      }
    }
  }

  private static void pause() {
    try {
      Thread.sleep(CONNECT_AGAIN_MS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Stopped while waiting for ClamAV", e);
    }
  }

  private static String ask(Socket socket, Path file) throws IOException {
    try {
      send(socket, file);
    } catch (IOException e) {
      // It stops reading when it refuses the file, and then says why.
      var reason = reply(socket);
      throw reason.isEmpty() ? e : new IOException(reason, e);
    }
    return reply(socket);
  }

  private static void send(Socket socket, Path file) throws IOException {
    var out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream(), CHUNK_BYTES));
    out.write("zINSTREAM\0".getBytes(StandardCharsets.US_ASCII));
    var chunk = new byte[CHUNK_BYTES];
    try (var in = Files.newInputStream(file)) {
      for (int size = in.read(chunk); size > 0; size = in.read(chunk)) {
        out.writeInt(size);
        out.write(chunk, 0, size);
      }
    }
    out.writeInt(0);
    out.flush();
  }

  private static String reply(Socket socket) throws IOException {
    return new String(
            socket.getInputStream().readNBytes(MAX_REPLY_BYTES), StandardCharsets.US_ASCII)
        .replace("\0", "")
        .strip();
  }

  /** Anything but these two answers means that it was not scanned. */
  private static ScanVerdict verdict(String reply) throws IOException {
    if (reply.equals("stream: OK")) {
      return ScanVerdict.CLEAN;
    }
    if (reply.startsWith("stream: ") && reply.endsWith(" FOUND")) {
      return ScanVerdict.INFECTED;
    }
    throw new IOException("Unexpected answer: " + reply);
  }

  private static void close(Socket socket) {
    try {
      socket.close();
    } catch (IOException e) {
      // Then it was closed already.
    }
  }
}
