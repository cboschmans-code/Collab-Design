package com.schippernaasttilde.collab.auth.domain.model;

import com.schippernaasttilde.collab.auth.domain.error.AuthError;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput;
import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidRequest;
import com.schippernaasttilde.collab.shared.domain.DomainEvents;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jmolecules.ddd.annotation.AggregateRoot;
import org.jmolecules.ddd.annotation.Identity;

@AggregateRoot
public final class Workspace extends DomainEvents<WorkspaceEvent> {

  /** Plain values, for storing a workspace and reading it back. The version is null until then. */
  public record State(
      UUID id,
      String name,
      String slug,
      UUID createdBy,
      boolean legalHold,
      String legalHoldReason,
      UUID legalHoldSetBy,
      Instant legalHoldSetAt,
      Instant deletedAt,
      Instant createdAt,
      Instant updatedAt,
      Long version) {}

  @Identity private final WorkspaceId id;
  private WorkspaceName name;
  private final WorkspaceSlug slug;
  private final UserId createdBy;
  private LegalHold legalHold; // null when there is none
  private Instant deletedAt;
  private final Instant createdAt;
  private Instant updatedAt;
  private final Long version;

  private Workspace(State state) {
    id = new WorkspaceId(state.id());
    name = new WorkspaceName(state.name());
    slug = new WorkspaceSlug(state.slug());
    createdBy = new UserId(state.createdBy());
    legalHold =
        state.legalHold()
            ? new LegalHold(
                state.legalHoldReason(), new UserId(state.legalHoldSetBy()), state.legalHoldSetAt())
            : null;
    deletedAt = state.deletedAt();
    createdAt = state.createdAt();
    updatedAt = state.updatedAt();
    version = state.version();
  }

  public static Validation<Seq<InvalidInput>, Workspace> validateThenCreate(
      WorkspaceId id, String name, String slug, UserId creator, Instant now) {
    return Validation.combine(
            WorkspaceName.validateThenCreate(name), WorkspaceSlug.validateThenCreate(slug))
        .ap((validName, validSlug) -> {
          var workspace =
              new Workspace(
                  new State(
                      id.value(),
                      validName.value(),
                      validSlug.value(),
                      creator.value(),
                      false,
                      null,
                      null,
                      null,
                      null,
                      now,
                      now,
                      null));
          workspace.registerEvent(new WorkspaceEvent.Created(id, validName, creator));
          return workspace;
        });
  }

  /** Reads back what {@link #state()} returned. */
  public static Workspace restore(State state) {
    return new Workspace(state);
  }

  public Either<AuthError, Void> rename(String newName, UserId actor, Instant now) {
    return WorkspaceName.validateThenCreate(newName)
        .toEither()
        .<AuthError>mapLeft(error -> new InvalidRequest(List.of(error)))
        .flatMap(valid -> {
          if (!valid.equals(name)) {
            registerEvent(new WorkspaceEvent.Renamed(id, name, valid, actor));
            name = valid;
            updatedAt = now;
          }
          return Either.right(null);
        });
  }

  public Either<AuthError, Void> placeLegalHold(String reason, UserId actor, Instant now) {
    return LegalHold.validateThenCreate(reason, actor, now)
        .toEither()
        .<AuthError>mapLeft(error -> new InvalidRequest(List.of(error)))
        .flatMap(valid -> {
          legalHold = valid;
          updatedAt = now;
          registerEvent(
              new WorkspaceEvent.LegalHoldChanged(id, Optional.of(valid.reason()), actor));
          return Either.right(null);
        });
  }

  public void liftLegalHold(UserId actor, Instant now) {
    if (legalHold != null) {
      legalHold = null;
      updatedAt = now;
      registerEvent(new WorkspaceEvent.LegalHoldChanged(id, Optional.empty(), actor));
    }
  }

  public Either<AuthError, Void> delete(UserId actor, Instant now) {
    if (legalHold != null) {
      return Either.left(new AuthError.WorkspaceError.LegalHold());
    }
    deletedAt = now;
    updatedAt = now;
    registerEvent(new WorkspaceEvent.Deleted(id, actor));
    return Either.right(null);
  }

  /** Whether it is still in time is up to the {@code RestorePolicy}. */
  public void restore(UserId actor, Instant now) {
    if (deletedAt != null) {
      deletedAt = null;
      updatedAt = now;
      registerEvent(new WorkspaceEvent.Restored(id, actor));
    }
  }

  /**
   * Raises the version, so that of two changes to the members at the same moment only one succeeds.
   * Otherwise two owners could demote each other.
   */
  public void membersChanged(Instant now) {
    updatedAt = now;
  }

  public WorkspaceId id() {
    return id;
  }

  public WorkspaceSlug slug() {
    return slug;
  }

  public boolean isDeleted() {
    return deletedAt != null;
  }

  public State state() {
    return new State(
        id.value(),
        name.value(),
        slug.value(),
        createdBy.value(),
        legalHold != null,
        legalHold == null ? null : legalHold.reason(),
        legalHold == null ? null : legalHold.setBy().value(),
        legalHold == null ? null : legalHold.setAt(),
        deletedAt,
        createdAt,
        updatedAt,
        version);
  }
}
