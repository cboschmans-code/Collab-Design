package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.Field;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.InvalidField;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.UUID;

@UseCase
public interface UpdateProfileUseCase {

  Either<AuthFailure, Void> handle(UpdateProfile command);

  /** What is null stays as it is. */
  record UpdateProfile(UUID userId, String displayName, UUID avatarAssetId, String timezone) {

    public UpdateProfile {
      if (isBlank(displayName) || isBlank(timezone)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, UpdateProfile> validateThenCreate(
        UUID userId, String displayName, UUID avatarAssetId, String timezone) {
      return Validation.combine(
              given(displayName, Field.DISPLAY_NAME), given(timezone, Field.TIMEZONE))
          .ap((validName, validTimezone) ->
              new UpdateProfile(userId, validName, avatarAssetId, validTimezone));
    }

    private static Validation<InvalidField, String> given(String raw, InvalidField field) {
      return isBlank(raw) ? Validation.invalid(field) : Validation.valid(raw);
    }

    private static boolean isBlank(String raw) {
      return raw != null && raw.isBlank();
    }
  }
}
