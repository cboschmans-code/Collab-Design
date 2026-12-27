package com.schippernaasttilde.collab.worker.adapter.out.modules;

import com.schippernaasttilde.collab.assets.OwnerType;
import com.schippernaasttilde.collab.assets.StoredFile;
import com.schippernaasttilde.collab.assets.StoredFiles;
import com.schippernaasttilde.collab.canvas.CanvasSnapshots;
import com.schippernaasttilde.collab.canvas.SnapshotData;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.CanvasContent;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.Canvases;
import com.schippernaasttilde.collab.worker.application.port.out.canvasrender.Picture;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
@Profile("worker")
class ModuleCanvases implements Canvases {

  private final CanvasSnapshots snapshots;
  private final StoredFiles files;
  private final JsonMapper json;

  ModuleCanvases(CanvasSnapshots snapshots, StoredFiles files, JsonMapper json) {
    this.snapshots = snapshots;
    this.files = files;
    this.json = json;
  }

  @Override
  public Optional<CanvasContent> latest(UUID documentId) {
    return snapshots.latest(documentId).map(this::content);
  }

  @Override
  public Optional<CanvasContent> version(UUID documentId, long version) {
    return snapshots.version(documentId, version).map(this::content);
  }

  private CanvasContent content(SnapshotData it) {
    return new CanvasContent(it.snapshotVersion(), it.yjsState(), pictures(it.projectionJson()));
  }

  /** There is no projection of a version whose browser sent one that is not valid. */
  private Set<UUID> pictures(String projection) {
    var ids = new HashSet<UUID>();
    if (projection != null) {
      for (var page : json.readTree(projection).path("pages")) {
        for (var layer : page.path("layers")) {
          uuid(layer.path("assetId").asString("")).ifPresent(ids::add);
        }
      }
    }
    return ids;
  }

  private static Optional<UUID> uuid(String text) {
    try {
      return Optional.of(UUID.fromString(text));
    } catch (IllegalArgumentException e) {
      return Optional.empty();
    }
  }

  @Override
  public List<Picture> ownPictures(UUID documentId, Set<UUID> assetIds) {
    return pictures(files.findOwnedBy(OwnerType.DOCUMENT, documentId, assetIds));
  }

  @Override
  public List<Picture> picturesFor(UUID userId, Set<UUID> assetIds) {
    return pictures(files.findReadableBy(userId, assetIds));
  }

  private static List<Picture> pictures(List<StoredFile> files) {
    return files.stream()
        .map(it ->
            new Picture(
                it.id(), it.objectKey(), it.contentType(), it.sizeBytes(), it.thumbnailKey()))
        .toList();
  }
}
