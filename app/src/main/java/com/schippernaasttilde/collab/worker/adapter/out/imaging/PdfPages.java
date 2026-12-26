package com.schippernaasttilde.collab.worker.adapter.out.imaging;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** One at a time, because a page can take a lot of memory. */
@Component
@Profile("worker")
class PdfPages implements DisposableBean {

  private static final Logger LOG = LoggerFactory.getLogger(PdfPages.class);
  private static final float POINTS_PER_INCH = 72;
  private static final float DPI = 150;

  /** Twice what the largest thumbnail needs. A page can say that it is as large as a field. */
  private static final float MAX_PIXELS = 2_048;

  private static final long TIMEOUT_SECONDS = 60;

  private final ExecutorService renderer =
      Executors.newSingleThreadExecutor(Thread.ofPlatform().name("pdf").daemon().factory());

  /** Gives up in time. The thread may go on for a while; until then, PDFs get no thumbnails. */
  boolean drawFirst(Path pdf, Path image) {
    var drawing = renderer.submit(() -> draw(pdf, image));
    try {
      return drawing.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      drawing.cancel(true);
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Stopped while drawing a PDF", e);
    } catch (java.util.concurrent.TimeoutException e) {
      drawing.cancel(true);
      LOG.warn("Drawing a PDF took too long");
      return false;
    } catch (java.util.concurrent.ExecutionException e) {
      // Damaged, protected with a password, or too large for the memory.
      LOG.warn("Could not draw a PDF: {}", e.getCause().toString());
      return false;
    }
  }

  private static boolean draw(Path pdf, Path image) throws IOException {
    try (var document = Loader.loadPDF(pdf.toFile(), IOUtils.createTempFileOnlyStreamCache())) {
      if (document.getNumberOfPages() == 0) {
        return false;
      }
      var size = document.getPage(0).getCropBox();
      var longest = Math.max(size.getWidth(), size.getHeight());
      if (longest <= 0) {
        return false;
      }
      var pages = new PDFRenderer(document);
      pages.setSubsamplingAllowed(true);
      var drawn = pages.renderImage(0, Math.min(DPI / POINTS_PER_INCH, MAX_PIXELS / longest));
      return ImageIO.write(drawn, "png", image.toFile());
    }
  }

  @Override
  public void destroy() {
    renderer.shutdownNow();
  }
}
