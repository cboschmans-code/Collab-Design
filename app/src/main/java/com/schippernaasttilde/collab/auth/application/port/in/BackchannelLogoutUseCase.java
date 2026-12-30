package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.Field;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.InvalidField;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;

/** Keycloak tells that one of its sessions has ended. */
@UseCase
public interface BackchannelLogoutUseCase {

  Either<AuthFailure, Void> handle(BackchannelLogout command);

  record BackchannelLogout(String logoutToken) {

    public BackchannelLogout {
      if (!Input.isText(logoutToken)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, BackchannelLogout> validateThenCreate(
        String logoutToken) {
      return Input.<InvalidField>text(logoutToken, Field.TOKEN)
          .map(validLogoutToken -> new BackchannelLogout(validLogoutToken))
          .mapError(io.vavr.collection.List::of);
    }

    /** Without what is secret, because commands may be logged. */
    @Override
    public String toString() {
      return "BackchannelLogout[...]";
    }
  }
}
