package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.Field;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.InvalidField;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.time.Instant;
import java.util.UUID;

/** Gives a new access token, and mostly a new refresh token too. */
@UseCase
public interface RefreshSessionUseCase {

  Either<AuthFailure, Refreshed> handle(RefreshSession command);

  record RefreshSession(String token) {

    public RefreshSession {
      if (!Input.isText(token)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, RefreshSession> validateThenCreate(String token) {
      return Input.<InvalidField>text(token, Field.TOKEN)
          .map(validToken -> new RefreshSession(validToken))
          .mapError(io.vavr.collection.List::of);
    }

    /** Without what is secret, because commands may be logged. */
    @Override
    public String toString() {
      return "RefreshSession[...]";
    }
  }

  record Refreshed(
      RefreshToken refreshToken, String accessToken, Instant expiresAt, Profile user) {}

  record Profile(UUID id, String displayName, String email, UUID avatarAssetId, String timezone) {}
}
