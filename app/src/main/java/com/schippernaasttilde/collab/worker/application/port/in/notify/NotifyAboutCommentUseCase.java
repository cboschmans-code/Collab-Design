package com.schippernaasttilde.collab.worker.application.port.in.notify;

import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure.InvalidField;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/** Tells people about a comment on a canvas. Can be repeated. */
@UseCase
public interface NotifyAboutCommentUseCase {

  void handle(NotifyAboutComment command);

  /**
   * @param text with mentions as ids
   */
  record NotifyAboutComment(
      UUID eventId,
      Instant at,
      UUID workspaceId,
      UUID documentId,
      String title,
      UUID threadId,
      UUID authorId,
      String text,
      Set<UUID> mentioned,
      Set<UUID> audience) {

    public NotifyAboutComment {
      if (!Input.isText(title) || !Input.areIds(mentioned) || !Input.areIds(audience)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
      mentioned = Set.copyOf(mentioned);
      audience = Set.copyOf(audience);
    }

    public static Validation<Seq<InvalidField>, NotifyAboutComment> validateThenCreate(
        UUID eventId,
        Instant at,
        UUID workspaceId,
        UUID documentId,
        String title,
        UUID threadId,
        UUID authorId,
        String text,
        Collection<UUID> mentioned,
        Collection<UUID> audience) {
      return Validation.combine(
              Input.text(title, InvalidField.TITLE),
              Input.ids(mentioned, InvalidField.MENTIONED),
              Input.ids(audience, InvalidField.AUDIENCE))
          .ap((validTitle, validMentioned, validAudience) ->
              new NotifyAboutComment(
                  eventId,
                  at,
                  workspaceId,
                  documentId,
                  validTitle,
                  threadId,
                  authorId,
                  text,
                  validMentioned,
                  validAudience));
    }
  }
}
