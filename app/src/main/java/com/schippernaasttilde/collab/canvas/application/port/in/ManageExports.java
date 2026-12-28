package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.view.ExportView;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.control.Either;
import java.util.UUID;

@UseCase
public interface ManageExports {

  /** Of the latest stored version. Returns the id of the export. */
  Either<CanvasFailure, UUID> request(NewExport export);

  /** Only for who asked for it, while they can open the document. */
  Either<CanvasFailure, ExportView> get(UUID userId, UUID exportId);

  /** From the worker. Changes nothing when the export is finished or gone. */
  void complete(UUID exportId, String objectKey);

  void fail(UUID exportId, String reason);

  /** Those that the worker never answered. */
  void failStuck();

  /** Deletes old exports with their files. */
  void deleteExpired();

  /**
   * @param pageId null for the first one
   */
  record NewExport(
      UUID userId, UUID documentId, ExportView.Format format, String pageId, double scale) {}
}
