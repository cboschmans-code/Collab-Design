package com.schippernaasttilde.collab.worker.adapter.out.files;

import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.ScratchSpace;
import com.schippernaasttilde.collab.worker.config.WorkerProperties;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.util.FileSystemUtils;

/** A directory per job. Its container may stop halfway, so old ones are removed at the start. */
@Component
@Profile("worker")
class TemporaryFiles implements ScratchSpace {

  private static final Logger LOG = LoggerFactory.getLogger(TemporaryFiles.class);
  private static final String PREFIX = "job-";

  /** Longer than any job. Another worker on this machine may be using the newer ones. */
  private static final Duration LEFT_BEHIND = Duration.ofHours(1);

  private final Path root;

  TemporaryFiles(WorkerProperties properties, Clock clock) throws IOException {
    root = Files.createDirectories(properties.tmpDir());
    var before = clock.instant().minus(LEFT_BEHIND);
    try (var directories = Files.newDirectoryStream(root, PREFIX + "*")) {
      for (var it : directories) {
        if (Files.getLastModifiedTime(it).toInstant().isBefore(before)) {
          delete(it);
        }
      }
    }
  }

  @Override
  public Scratch open() {
    try {
      var directory = Files.createTempDirectory(root, PREFIX);
      return new Scratch() {
        @Override
        public Path file(String name) {
          return directory.resolve(name);
        }

        @Override
        public void close() {
          delete(directory);
        }
      };
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static void delete(Path directory) {
    try {
      FileSystemUtils.deleteRecursively(directory);
    } catch (IOException e) {
      LOG.warn("Could not remove {}", directory, e);
    }
  }
}
