package com.schippernaasttilde.collab.worker.application.port.in.search;

import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure.InvalidField;
import io.vavr.collection.List;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
import java.time.Instant;
import java.util.UUID;

/** Can be repeated, and may arrive late. */
@UseCase
public interface IndexDocumentUseCase {

  void handle(IndexDocument command);

  /**
   * @param text empty when nothing is written on the canvas
   */
  record IndexDocument(UUID workspaceId, UUID documentId, String title, String text, Instant at) {

    public IndexDocument {
      if (!Input.isText(title)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, IndexDocument> validateThenCreate(
        UUID workspaceId, UUID documentId, String title, String text, Instant at) {
      return Input.text(title, InvalidField.TITLE)
          .map(validTitle -> new IndexDocument(workspaceId, documentId, validTitle, text, at))
          .mapError(List::of);
    }
  }
}
