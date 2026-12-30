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

/** Tells people that they can open a canvas now. Can be repeated. */
@UseCase
public interface NotifyAboutSharedDocumentUseCase {

  void handle(NotifyAboutSharedDocument command);

  record NotifyAboutSharedDocument(
      UUID eventId,
      Instant at,
      UUID workspaceId,
      UUID documentId,
      String title,
      UUID sharedBy,
      Set<UUID> audience) {

    public NotifyAboutSharedDocument {
      if (!Input.isText(title) || !Input.areIds(audience)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
      audience = Set.copyOf(audience);
    }

    public static Validation<Seq<InvalidField>, NotifyAboutSharedDocument> validateThenCreate(
        UUID eventId,
        Instant at,
        UUID workspaceId,
        UUID documentId,
        String title,
        UUID sharedBy,
        Collection<UUID> audience) {
      return Validation.combine(
              Input.text(title, InvalidField.TITLE), Input.ids(audience, InvalidField.AUDIENCE))
          .ap((validTitle, validAudience) ->
              new NotifyAboutSharedDocument(
                  eventId, at, workspaceId, documentId, validTitle, sharedBy, validAudience));
    }
  }
}
