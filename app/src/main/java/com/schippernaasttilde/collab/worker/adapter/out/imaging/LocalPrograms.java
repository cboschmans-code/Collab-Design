package com.schippernaasttilde.collab.worker.adapter.out.imaging;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("worker")
class LocalPrograms implements Programs {

  private static final Logger LOG = LoggerFactory.getLogger(LocalPrograms.class);
  private static final long TIMEOUT_SECONDS = 60;

  @Override
  public Optional<String> run(List<String> command) {
    var builder = new ProcessBuilder(command).redirectErrorStream(true);
    // Leaves out the readers that libvips does not trust with files from strangers.
    builder.environment().put("VIPS_BLOCK_UNTRUSTED", "1");
    try {
      var process = builder.start();
      // Reading blocks until the program ends, so something else has to stop one that hangs.
      var deadline =
          CompletableFuture.runAsync(
              process::destroyForcibly,
              CompletableFuture.delayedExecutor(TIMEOUT_SECONDS, TimeUnit.SECONDS));
      try (var out = process.getInputStream()) {
        var output = new String(out.readAllBytes(), StandardCharsets.UTF_8);
        if (process.waitFor() == 0) {
          return Optional.of(output);
        }
        LOG.warn("{} failed: {}", command.getFirst(), output.strip());
        return Optional.empty();
      } finally {
        deadline.cancel(false);
        process.destroyForcibly();
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Stopped while running " + command.getFirst(), e);
    } catch (IOException e) {
      LOG.error("Could not run {}", command.getFirst(), e); // not installed
      return Optional.empty();
    }
  }
}
