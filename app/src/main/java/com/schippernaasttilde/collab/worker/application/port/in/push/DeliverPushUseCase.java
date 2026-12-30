package com.schippernaasttilde.collab.worker.application.port.in.push;

import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure.InvalidField;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
import java.time.Instant;
import java.util.UUID;

/**
 * Sends pushes to the browsers of someone who is not looking at the app. Can be repeated: a browser
 * that got it does not get it again.
 */
@UseCase
public interface DeliverPushUseCase {

  void handle(DeliverPush command);

  /**
   * @param containerId the channel or document it is about
   * @param body may be empty
   */
  record DeliverPush(
      UUID notificationId,
      UUID userId,
      UUID containerId,
      boolean urgent,
      String title,
      String body,
      String link,
      Instant requestedAt) {

    public DeliverPush {
      if (!Input.isText(title) || !Input.isText(link)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, DeliverPush> validateThenCreate(
        UUID notificationId,
        UUID userId,
        UUID containerId,
        boolean urgent,
        String title,
        String body,
        String link,
        Instant requestedAt) {
      return Validation.combine(
              Input.text(title, InvalidField.TITLE), Input.text(link, InvalidField.LINK))
          .ap((validTitle, validLink) ->
              new DeliverPush(
                  notificationId,
                  userId,
                  containerId,
                  urgent,
                  validTitle,
                  body,
                  validLink,
                  requestedAt));
    }
  }
}
