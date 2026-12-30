package com.schippernaasttilde.collab.worker.application.port.in.notify;

import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import com.schippernaasttilde.collab.worker.application.port.in.WorkerFailure.InvalidField;
import io.vavr.collection.List;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/** Changes nothing about those of others. */
@UseCase
public interface MarkNotificationsReadUseCase {

  void handle(MarkNotificationsRead command);

  record MarkNotificationsRead(UUID userId, Set<UUID> ids) {

    public MarkNotificationsRead {
      if (!Input.areIds(ids)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
      ids = Set.copyOf(ids);
    }

    public static Validation<Seq<InvalidField>, MarkNotificationsRead> validateThenCreate(
        UUID userId, Collection<UUID> ids) {
      return Input.ids(ids, InvalidField.NOTIFICATIONS)
          .map(validIds -> new MarkNotificationsRead(userId, validIds))
          .mapError(List::of);
    }
  }
}
