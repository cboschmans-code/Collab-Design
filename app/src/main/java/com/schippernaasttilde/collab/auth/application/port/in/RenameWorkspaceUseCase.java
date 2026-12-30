package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.Field;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.InvalidField;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.UUID;

@UseCase
public interface RenameWorkspaceUseCase {

  Either<AuthFailure, Void> handle(RenameWorkspace command);

  record RenameWorkspace(UUID actorId, UUID workspaceId, String name) {

    public RenameWorkspace {
      if (!Input.isText(name)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, RenameWorkspace> validateThenCreate(
        UUID actorId, UUID workspaceId, String name) {
      return Input.<InvalidField>text(name, Field.WORKSPACE_NAME)
          .map(validName -> new RenameWorkspace(actorId, workspaceId, validName))
          .mapError(io.vavr.collection.List::of);
    }
  }
}
