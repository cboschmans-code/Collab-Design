package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.Field;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.InvalidField;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.UUID;

/** Sets it or lifts it. */
@UseCase
public interface SetLegalHoldUseCase {

  Either<AuthFailure, Void> handle(SetLegalHold command);

  /**
   * @param reason only needed to set it
   */
  record SetLegalHold(UUID actorId, UUID workspaceId, boolean enabled, String reason) {

    public SetLegalHold {
      if (!isComplete(enabled, reason)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, SetLegalHold> validateThenCreate(
        UUID actorId, UUID workspaceId, boolean enabled, String reason) {
      return isComplete(enabled, reason)
          ? Validation.valid(new SetLegalHold(actorId, workspaceId, enabled, reason))
          : Validation.invalid(io.vavr.collection.List.of(Field.LEGAL_HOLD_REASON));
    }

    private static boolean isComplete(boolean enabled, String reason) {
      return !enabled || Input.isText(reason);
    }
  }
}
