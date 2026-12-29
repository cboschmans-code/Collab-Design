package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.InvalidField;
import com.schippernaasttilde.collab.canvas.application.view.ExportView;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.List;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.UUID;

/** Of the latest stored version. Returns the id of the export. */
@UseCase
public interface RequestExportUseCase {

  Either<CanvasFailure, UUID> handle(RequestExport command);

  /**
   * @param pageId null for the first one
   */
  record RequestExport(
      UUID userId, UUID documentId, ExportView.Format format, String pageId, double scale) {

    public RequestExport {
      if (pageId != null && !Input.isText(pageId)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, RequestExport> validateThenCreate(
        UUID userId, UUID documentId, ExportView.Format format, String pageId, double scale) {
      return (pageId == null
              ? Validation.<InvalidField, String>valid(null)
              : Input.text(pageId, InvalidField.PAGE))
          .map(validPage -> new RequestExport(userId, documentId, format, validPage, scale))
          .mapError(List::of);
    }
  }
}
