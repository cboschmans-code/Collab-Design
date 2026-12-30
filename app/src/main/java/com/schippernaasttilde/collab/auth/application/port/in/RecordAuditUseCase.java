package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.Field;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.InvalidField;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
import java.util.Map;
import java.util.UUID;

/** Backs the module API, for what other modules do. */
@UseCase
public interface RecordAuditUseCase {

  void handle(RecordAudit command);

  /**
   * @param actorId null for the system
   */
  record RecordAudit(UUID workspaceId, UUID actorId, String action, Map<String, String> details) {

    public RecordAudit {
      if (!Input.isText(action)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
    }

    public static Validation<Seq<InvalidField>, RecordAudit> validateThenCreate(
        UUID workspaceId, UUID actorId, String action, Map<String, String> details) {
      return Input.<InvalidField>text(action, Field.AUDIT_ACTION)
          .map(validAction -> new RecordAudit(workspaceId, actorId, validAction, details))
          .mapError(io.vavr.collection.List::of);
    }
  }
}
