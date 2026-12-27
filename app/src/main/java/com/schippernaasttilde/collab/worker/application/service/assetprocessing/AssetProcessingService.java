package com.schippernaasttilde.collab.worker.application.service.assetprocessing;

import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure;
import com.schippernaasttilde.collab.worker.application.port.in.assetprocessing.ProcessAsset;
import com.schippernaasttilde.collab.worker.application.port.in.search.IndexContent;
import com.schippernaasttilde.collab.worker.application.port.in.search.IndexContent.IndexedFile;
import com.schippernaasttilde.collab.worker.application.port.out.ObjectStore;
import com.schippernaasttilde.collab.worker.application.port.out.WorkerMetrics;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.ContentTypeDetector;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.DetectedType;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.JobResultPublisher;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.ProcessedAsset;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.ProcessedAsset.Outcome;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.ScratchSpace;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.ScratchSpace.Scratch;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.Thumbnailer;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.Thumbnailer.Size;
import com.schippernaasttilde.collab.worker.application.port.out.assetprocessing.VirusScanner;
import com.schippernaasttilde.collab.worker.application.service.WorkerFailures;
import com.schippernaasttilde.collab.worker.domain.error.WorkerError;
import com.schippernaasttilde.collab.worker.domain.error.WorkerError.SourceObjectMissing;
import com.schippernaasttilde.collab.worker.domain.model.assetprocessing.ImageSize;
import com.schippernaasttilde.collab.worker.domain.service.assetprocessing.ThumbnailPolicy;
import io.vavr.control.Either;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class AssetProcessingService implements ProcessAsset {

  private static final Logger LOG = LoggerFactory.getLogger(AssetProcessingService.class);

  private record Picture(Path file, Optional<Size> size) {}

  private final ObjectStore objects;
  private final ScratchSpace scratchSpace;
  private final VirusScanner scanner;
  private final ContentTypeDetector types;
  private final Thumbnailer thumbnailer;
  private final JobResultPublisher results;
  private final IndexContent index;
  private final WorkerMetrics metrics;

  public AssetProcessingService(
      ObjectStore objects,
      ScratchSpace scratchSpace,
      VirusScanner scanner,
      ContentTypeDetector types,
      Thumbnailer thumbnailer,
      JobResultPublisher results,
      IndexContent index,
      WorkerMetrics metrics) {
    this.objects = objects;
    this.scratchSpace = scratchSpace;
    this.scanner = scanner;
    this.types = types;
    this.thumbnailer = thumbnailer;
    this.results = results;
    this.index = index;
    this.metrics = metrics;
  }

  @Override
  public Either<WorkerFailure, Void> process(UploadedFile file) {
    return metrics
        .measure(
            "assets",
            () -> {
              try (var scratch = scratchSpace.open()) {
                return process(file, scratch);
              }
            })
        .mapLeft(WorkerFailures::of);
  }

  private Either<WorkerError, Void> process(UploadedFile file, Scratch scratch) {
    var original = scratch.file("original");
    var sha256 = objects.download(file.objectKey(), original);
    if (sha256.isEmpty()) {
      return Either.left(new SourceObjectMissing(file.objectKey()));
    }
    switch (scanner.scan(original)) {
      case INFECTED -> quarantine(file, sha256);
      case CLEAN -> accept(file, sha256, original, scratch);
    }
    return Either.right(null);
  }

  /** Reports first: if deleting fails, a retry still finds the file and gives the same result. */
  private void quarantine(UploadedFile file, Optional<String> sha256) {
    LOG.warn("Asset {} is infected", file.assetId());
    metrics.infected();
    results.publish(
        result(file, Outcome.INFECTED, List.of(), Optional.empty(), sha256, Optional.empty()));
    objects.delete(List.of(file.objectKey()));
  }

  private void accept(UploadedFile file, Optional<String> sha256, Path original, Scratch scratch) {
    var type = types.detect(original, file.contentType());
    var picture = picture(original, type, scratch);
    var thumbnails = picture.map(it -> thumbnails(file, it, scratch)).orElse(List.of());
    results.publish(
        result(
            file,
            Outcome.CLEAN,
            thumbnails,
            picture.flatMap(Picture::size),
            sha256,
            type.conclusive()));
    if (file.owner() != UploadedFile.Owner.USER) { // an avatar is in no channel or document
      index.onFileReady(
          new IndexedFile(
              file.workspaceId(),
              file.assetId(),
              file.ownerId(),
              file.owner() == UploadedFile.Owner.DOCUMENT,
              file.uploadedBy(),
              file.fileName(),
              file.uploadedAt()));
    }
  }

  private Optional<Picture> picture(Path original, DetectedType type, Scratch scratch) {
    if (ThumbnailPolicy.isImage(type.actual())) {
      return thumbnailer.sizeOf(original).map(it -> new Picture(original, Optional.of(it)));
    }
    if (ThumbnailPolicy.isPdf(type.actual())) {
      var page = scratch.file("page.png");
      return thumbnailer.drawFirstPage(original, page)
          ? Optional.of(new Picture(page, Optional.empty()))
          : Optional.empty();
    }
    return Optional.empty();
  }

  /** All of them or none. */
  private List<String> thumbnails(UploadedFile file, Picture picture, Scratch scratch) {
    if (!picture.size().map(AssetProcessingService::isSmallEnough).orElse(true)) {
      return List.of();
    }
    var made = new LinkedHashMap<String, Path>();
    for (int side : ThumbnailPolicy.SIDES) {
      var thumbnail = scratch.file(side + ".webp");
      if (!thumbnailer.shrink(picture.file(), side, thumbnail)) {
        return List.of();
      }
      made.put(ThumbnailPolicy.key(file.workspaceId(), file.assetId(), side), thumbnail);
    }
    made.forEach(objects::putThumbnail);
    return List.copyOf(made.keySet());
  }

  private static boolean isSmallEnough(Size size) {
    return ThumbnailPolicy.isSmallEnough(new ImageSize(size.width(), size.height()));
  }

  @Override
  public void giveUp(UploadedFile file) {
    LOG.warn("Asset {} could not be scanned", file.assetId());
    results.publish(
        result(
            file, Outcome.FAILED, List.of(), Optional.empty(), Optional.empty(), Optional.empty()));
  }

  private static ProcessedAsset result(
      UploadedFile file,
      Outcome outcome,
      List<String> thumbnails,
      Optional<Size> size,
      Optional<String> sha256,
      Optional<String> contentType) {
    return new ProcessedAsset(
        file.workspaceId(),
        file.assetId(),
        file.ownerId(),
        outcome,
        thumbnails,
        size,
        sha256,
        contentType);
  }
}
