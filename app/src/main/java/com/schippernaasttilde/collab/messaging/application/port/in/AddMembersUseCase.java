package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.InvalidField;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.List;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/** With only the caller's own id, they join. */
@UseCase
public interface AddMembersUseCase {

  Either<MessagingFailure, Void> handle(AddMembers command);

  record AddMembers(UUID userId, UUID channelId, Set<UUID> newMembers) {

    public AddMembers {
      if (!Input.areIds(newMembers)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, AddMembers> validateThenCreate(
        UUID userId, UUID channelId, Collection<UUID> newMembers) {
      return Input.ids(newMembers, InvalidField.USER_IDS)
          .map(it -> new AddMembers(userId, channelId, it))
          .<Seq<InvalidField>>mapError(List::of);
    }
  }
}
