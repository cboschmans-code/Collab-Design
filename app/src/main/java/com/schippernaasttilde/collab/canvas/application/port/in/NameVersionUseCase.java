package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.InvalidField;
import com.schippernaasttilde.collab.canvas.application.view.VersionView;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.List;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.UUID;

/** Names the latest version. */
@UseCase
public interface NameVersionUseCase {

  Either<CanvasFailure, VersionView> handle(NameVersion command);

  record NameVersion(UUID userId, UUID documentId, String name) {

    public NameVersion {
      if (!Input.isText(name)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, NameVersion> validateThenCreate(
        UUID userId, UUID documentId, String name) {
      return Input.text(name, InvalidField.VERSION_NAME)
          .map(validName -> new NameVersion(userId, documentId, validName))
          .mapError(List::of);
    }
  }
}
