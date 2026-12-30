package com.schippernaasttilde.collab.worker.application.port.in.canvasrender;

import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure.InvalidField;
import io.vavr.collection.List;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
import java.util.UUID;

/** Makes the file and reports it. Throws when it may succeed at another time. Can be repeated. */
@UseCase
public interface RenderExportUseCase {

  void handle(RenderExport command);

  /**
   * @param pageId null for the first page
   * @param scale pixels per unit of the canvas
   */
  record RenderExport(
      UUID workspaceId,
      UUID exportId,
      UUID documentId,
      long snapshotVersion,
      Format format,
      String pageId,
      double scale,
      UUID requestedBy) {

    public RenderExport {
      if (pageId != null && !Input.isText(pageId)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, RenderExport> validateThenCreate(
        UUID workspaceId,
        UUID exportId,
        UUID documentId,
        long snapshotVersion,
        Format format,
        String pageId,
        double scale,
        UUID requestedBy) {
      return (pageId == null
              ? Validation.<InvalidField, String>valid(null)
              : Input.text(pageId, InvalidField.PAGE))
          .map(validPageId ->
              new RenderExport(
                  workspaceId,
                  exportId,
                  documentId,
                  snapshotVersion,
                  format,
                  validPageId,
                  scale,
                  requestedBy))
          .mapError(List::of);
    }

    public enum Format {
      PNG,
      PDF
    }
  }
}
