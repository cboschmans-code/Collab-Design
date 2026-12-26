package com.schippernaasttilde.collab.worker.domain.model.canvasrender;

import java.util.UUID;
import org.jmolecules.ddd.annotation.ValueObject;

/**
 * A file of a canvas that someone waits for.
 *
 * @param pageId null for the first page
 * @param scale pixels per unit of the canvas
 */
@ValueObject
public record RequestedExport(
    UUID workspaceId,
    UUID exportId,
    UUID documentId,
    long snapshotVersion,
    Format format,
    String pageId,
    double scale,
    UUID requestedBy) {

  public enum Format {
    PNG("png", "image/png"),
    PDF("pdf", "application/pdf");

    private final String extension;
    private final String contentType;

    Format(String extension, String contentType) {
      this.extension = extension;
      this.contentType = contentType;
    }

    public String extension() {
      return extension;
    }

    public String contentType() {
      return contentType;
    }
  }

  public String key() {
    return workspaceId + "/" + exportId + "." + format.extension();
  }
}
