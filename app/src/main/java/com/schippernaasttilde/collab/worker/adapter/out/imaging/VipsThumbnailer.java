package com.schippernaasttilde.collab.worker.adapter.out.imaging;

import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.Thumbnailer;
import com.schippernaasttilde.collab.worker.domain.model.assetprocessing.ImageSize;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("worker")
class VipsThumbnailer implements Thumbnailer {

  private final Programs programs;
  private final PdfPages pdfs;

  VipsThumbnailer(Programs programs, PdfPages pdfs) {
    this.programs = programs;
    this.pdfs = pdfs;
  }

  @Override
  public Optional<ImageSize> sizeOf(Path image) {
    var header = programs.run(List.of("vipsheader", "-a", image.toString()));
    if (header.isEmpty()) {
      return Optional.empty();
    }
    var width = field(header.get(), "width");
    var height = field(header.get(), "height");
    if (width.isEmpty() || height.isEmpty()) {
      return Optional.empty();
    }
    // From 5 on, the camera was held on its side.
    var turned = field(header.get(), "orientation").orElse(1) >= 5;
    return Optional.of(
        turned
            ? new ImageSize(height.getAsInt(), width.getAsInt())
            : new ImageSize(width.getAsInt(), height.getAsInt()));
  }

  private static OptionalInt field(String header, String name) {
    return header
        .lines()
        .filter(it -> it.matches(name + ": \\d{1,9}"))
        .mapToInt(it -> Integer.parseInt(it.substring(name.length() + 2)))
        .findFirst();
  }

  @Override
  public boolean drawFirstPage(Path pdf, Path image) {
    return pdfs.drawFirst(pdf, image);
  }

  @Override
  public boolean shrink(Path image, int longestSide, Path thumbnail) {
    var command =
        List.of(
            "vipsthumbnail",
            image.toString(),
            "--size=" + longestSide + "x" + longestSide + ">", // > only makes it smaller
            "--output-profile=srgb",
            "--path=" + thumbnail + "[Q=80,keep=none]"); // no metadata: a photo knows where it was
    return programs.run(command).isPresent() && Files.exists(thumbnail);
  }
}
