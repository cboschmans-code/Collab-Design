package com.schippernaasttilde.collab.worker.application.port.in.notify;

import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure.InvalidField;
import io.vavr.collection.List;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.UUID;

/** Sends pushes to this browser from now on. Can be repeated. */
@UseCase
public interface AddBrowserUseCase {

  Either<WorkerFailure, Void> handle(AddBrowser command);

  /**
   * @param userAgent null when unknown
   */
  record AddBrowser(UUID userId, String endpoint, String p256dh, String auth, String userAgent) {

    public AddBrowser {
      if (!isComplete(endpoint, p256dh, auth)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, AddBrowser> validateThenCreate(
        UUID userId, String endpoint, String p256dh, String auth, String userAgent) {
      return isComplete(endpoint, p256dh, auth)
          ? Validation.valid(new AddBrowser(userId, endpoint, p256dh, auth, userAgent))
          : Validation.invalid(List.of(InvalidField.PUSH_SUBSCRIPTION));
    }

    private static boolean isComplete(String endpoint, String p256dh, String auth) {
      return Input.isText(endpoint) && Input.isText(p256dh) && Input.isText(auth);
    }

    /** Without what is secret, because commands may be logged. */
    @Override
    public String toString() {
      return "AddBrowser[...]";
    }
  }
}
