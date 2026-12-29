package com.schippernaasttilde.collab.canvas.application.port.in;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure.InvalidField;
import com.schippernaasttilde.collab.canvas.application.view.GrantView;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/** Shares a document with exactly these people, channels and the workspace. */
@UseCase
public interface ReplaceGrantsUseCase {

  Either<CanvasFailure, Void> handle(ReplaceGrants command);

  /** Nobody is in the list twice, because it would not be clear which role they get. */
  record ReplaceGrants(UUID userId, UUID documentId, List<NewGrant> grants) {

    public ReplaceGrants {
      if (!areGrants(grants)) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
      grants = List.copyOf(grants);
    }

    public static Validation<Seq<InvalidField>, ReplaceGrants> validateThenCreate(
        UUID userId, UUID documentId, List<NewGrant> grants) {
      return areGrants(grants)
          ? Validation.valid(new ReplaceGrants(userId, documentId, grants))
          : Validation.invalid(io.vavr.collection.List.of(InvalidField.GRANTS));
    }

    private static boolean areGrants(List<NewGrant> grants) {
      var subjects = new HashSet<NewGrant>();
      return grants != null
          && grants.stream()
              .allMatch(it -> it != null && it.isComplete() && subjects.add(it.subject()));
    }
  }

  /**
   * @param subjectId may be null for the workspace, and is not used for it
   */
  record NewGrant(GrantView.SubjectType type, UUID subjectId, GrantView.Role role) {

    private boolean isComplete() {
      return type != null
          && role != null
          && (type == GrantView.SubjectType.WORKSPACE || subjectId != null);
    }

    /** The same for every grant to the same subject. */
    private NewGrant subject() {
      return new NewGrant(type, type == GrantView.SubjectType.WORKSPACE ? null : subjectId, null);
    }
  }
}
