package com.schippernaasttilde.collab.worker.application.port.in.notify;

import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure.InvalidField;
import io.vavr.collection.List;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
import java.util.UUID;

/** Changes nothing when it is not a browser of this user. */
@UseCase
public interface RemoveBrowserUseCase {

  void handle(RemoveBrowser command);

  record RemoveBrowser(UUID userId, String endpoint) {

    public RemoveBrowser {
      if (!Input.isText(endpoint)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, RemoveBrowser> validateThenCreate(
        UUID userId, String endpoint) {
      return Input.text(endpoint, InvalidField.PUSH_SUBSCRIPTION)
          .map(validEndpoint -> new RemoveBrowser(userId, validEndpoint))
          .mapError(List::of);
    }

    /** Without what is secret, because commands may be logged. */
    @Override
    public String toString() {
      return "RemoveBrowser[...]";
    }
  }
}
