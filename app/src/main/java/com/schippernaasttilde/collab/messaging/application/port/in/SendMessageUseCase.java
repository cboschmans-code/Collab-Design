package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.InvalidField;
import com.schippernaasttilde.collab.messaging.application.view.MessageView;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/** The same {@code clientId} returns the message that was already sent. */
@UseCase
public interface SendMessageUseCase {

  Either<MessagingFailure, MessageView> handle(SendMessage command);

  /**
   * @param text may be blank when there are files
   * @param threadRootId null when this is not a reply
   */
  record SendMessage(
      UUID userId,
      UUID channelId,
      UUID clientId,
      String text,
      UUID threadRootId,
      Set<UUID> assetIds) {

    public SendMessage {
      if (clientId == null || !Input.areIds(assetIds) || !hasContent(text, assetIds)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, SendMessage> validateThenCreate(
        UUID userId,
        UUID channelId,
        UUID clientId,
        String text,
        UUID threadRootId,
        Collection<UUID> assetIds) {
      return Validation.combine(
              present(clientId, clientId != null, InvalidField.CLIENT_ID),
              present(text, hasContent(text, assetIds), InvalidField.TEXT),
              Input.ids(assetIds, InvalidField.ASSET_IDS))
          .ap((validClientId, validText, validIds) ->
              new SendMessage(userId, channelId, validClientId, validText, threadRootId, validIds));
    }

    private static boolean hasContent(String text, Collection<UUID> assetIds) {
      return Input.isText(text) || assetIds != null && !assetIds.isEmpty();
    }

    private static <T> Validation<InvalidField, T> present(
        T value, boolean isPresent, InvalidField field) {
      return isPresent ? Validation.valid(value) : Validation.invalid(field);
    }
  }
}
