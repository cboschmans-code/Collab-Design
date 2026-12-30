package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.Field;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.InvalidField;
import com.schippernaasttilde.collab.auth.application.view.WorkspaceView;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.UUID;

/** The creator becomes its owner. */
@UseCase
public interface CreateWorkspaceUseCase {

  Either<AuthFailure, WorkspaceView> handle(CreateWorkspace command);

  record CreateWorkspace(UUID actorId, String name, String slug) {

    public CreateWorkspace {
      if (!Input.isText(name) || !Input.isText(slug)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, CreateWorkspace> validateThenCreate(
        UUID actorId, String name, String slug) {
      return Validation.combine(
              Input.<InvalidField>text(name, Field.WORKSPACE_NAME),
              Input.<InvalidField>text(slug, Field.SLUG))
          .ap((validName, validSlug) -> new CreateWorkspace(actorId, validName, validSlug));
    }
  }
}
