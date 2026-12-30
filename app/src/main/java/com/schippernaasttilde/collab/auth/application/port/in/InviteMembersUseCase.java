package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.auth.WorkspaceRole;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.Email;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.Field;
import com.schippernaasttilde.collab.auth.application.port.in.AuthFailure.InvalidField;
import com.schippernaasttilde.collab.shared.usecase.Input;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.util.List;
import java.util.UUID;

/** Invites nobody when one of the addresses is not valid. */
@UseCase
public interface InviteMembersUseCase {

  Either<AuthFailure, Invited> handle(InviteMembers command);

  /** The addresses stay as they are, also repeats: errors tell the position in the request. */
  record InviteMembers(UUID actorId, UUID workspaceId, List<String> emails, WorkspaceRole role) {

    public InviteMembers {
      if (!missing(emails).isEmpty()) {
        throw new IllegalArgumentException("Use validateThenCreate");
      }
      emails = List.copyOf(emails);
    }

    public static Validation<Seq<InvalidField>, InviteMembers> validateThenCreate(
        UUID actorId, UUID workspaceId, List<String> emails, WorkspaceRole role) {
      var missing = missing(emails);
      return missing.isEmpty()
          ? Validation.valid(new InviteMembers(actorId, workspaceId, emails, role))
          : Validation.invalid(missing);
    }

    private static Seq<InvalidField> missing(List<String> emails) {
      if (emails == null) {
        return io.vavr.collection.List.of(Field.EMAILS);
      }
      return io.vavr.collection.List.range(0, emails.size())
          .filter(it -> !Input.isText(emails.get(it)))
          .map(Email::new);
    }
  }

  /**
   * @param added addresses of users who are members now, or already were
   * @param invited addresses with a pending invitation
   */
  record Invited(List<String> added, List<String> invited) {}
}
