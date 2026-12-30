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

/** Tells people that someone wrote to them. Can be repeated. */
@UseCase
public interface NotifyAboutMessageUseCase {

  void handle(NotifyAboutMessage command);

  /**
   * @param threadRootId null when it is not a reply
   * @param text with mentions as ids, empty when the message only has files
   */
  record NotifyAboutMessage(
      UUID eventId,
      Instant at,
      UUID workspaceId,
      UUID messageId,
      UUID channelId,
      UUID threadRootId,
      UUID authorId,
      String text,
      Set<UUID> mentioned,
      Set<UUID> audience) {

    public NotifyAboutMessage {
      if (!Input.areIds(mentioned) || !Input.areIds(audience)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
      mentioned = Set.copyOf(mentioned);
      audience = Set.copyOf(audience);
    }

    public static Validation<Seq<InvalidField>, NotifyAboutMessage> validateThenCreate(
        UUID eventId,
        Instant at,
        UUID workspaceId,
        UUID messageId,
        UUID channelId,
        UUID threadRootId,
        UUID authorId,
        String text,
        Collection<UUID> mentioned,
        Collection<UUID> audience) {
      return Validation.combine(
              Input.ids(mentioned, InvalidField.MENTIONED),
              Input.ids(audience, InvalidField.AUDIENCE))
          .ap((validMentioned, validAudience) ->
              new NotifyAboutMessage(
                  eventId,
                  at,
                  workspaceId,
                  messageId,
                  channelId,
                  threadRootId,
                  authorId,
                  text,
                  validMentioned,
                  validAudience));
    }
  }
}
