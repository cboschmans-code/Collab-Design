package com.schippernaasttilde.collab.messaging.application.port.in;

import com.schippernaasttilde.collab.messaging.application.port.in.MessagingFailure.InvalidField;
import com.schippernaasttilde.collab.messaging.application.view.ChannelView;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.List;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/** Finds the DM of exactly these people, and creates it when needed. */
@UseCase
public interface OpenDmUseCase {

  Either<MessagingFailure, ChannelView> handle(OpenDm command);

  /**
   * @param others at least one, without the caller
   */
  record OpenDm(UUID userId, UUID workspaceId, Set<UUID> others) {

    public OpenDm {
      if (!Input.areIds(others) || others.isEmpty() || others.contains(userId)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    /**
     * @param people may include the caller
     */
    public static Validation<Seq<InvalidField>, OpenDm> validateThenCreate(
        UUID userId, UUID workspaceId, Collection<UUID> people) {
      return Input.ids(people, InvalidField.DM_MEMBERS)
          .flatMap(ids -> {
            var others = new LinkedHashSet<>(ids);
            others.remove(userId);
            return others.isEmpty()
                ? Validation.<InvalidField, OpenDm>invalid(InvalidField.DM_MEMBERS)
                : Validation.<InvalidField, OpenDm>valid(
                    new OpenDm(userId, workspaceId, Collections.unmodifiableSet(others)));
          })
          .<Seq<InvalidField>>mapError(List::of);
    }
  }
}
