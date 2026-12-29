package com.schippernaasttilde.collab.canvas.domain.model;

import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.OwnerAccessFixed;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.DocumentError.TooManyGrants;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidRequest;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.SnapshotError.StaleBaseVersion;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.SnapshotError.StateTooLarge;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.jmolecules.ddd.annotation.AggregateRoot;
import org.jmolecules.ddd.annotation.Identity;

/** What we know about a document. Its content is in the snapshots. */
@AggregateRoot
public final class CanvasDocument {

  /** Plain values, for storing a document and reading it back. The version is null until then. */
  public record State(
      UUID id,
      UUID workspaceId,
      String title,
      UUID ownerId,
      Set<GrantState> grants,
      long currentSnapshotVersion,
      long stateBytes,
      ProjectionStatus projectionStatus,
      Instant lastEditedAt,
      String thumbnailKey,
      Instant deletedAt,
      Instant createdAt,
      Instant updatedAt,
      Long version) {}

  public record GrantState(
      GrantSubject.Type subjectType,
      UUID subjectId,
      GrantRole role,
      UUID grantedBy,
      Instant grantedAt) {}

  @Identity private final DocumentId id;
  private final WorkspaceId workspaceId;
  private DocumentTitle title;
  private UserId owner;
  private final Map<GrantSubject, Grant> grants = new LinkedHashMap<>();
  private long snapshotVersion;
  private long stateBytes;
  private ProjectionStatus projectionStatus;
  private Instant lastEditedAt;
  private String thumbnailKey;
  private Instant deletedAt;
  private final Instant createdAt;
  private Instant updatedAt;
  private final Long version;

  private CanvasDocument(State state) {
    id = new DocumentId(state.id());
    workspaceId = new WorkspaceId(state.workspaceId());
    title = new DocumentTitle(state.title());
    owner = new UserId(state.ownerId());
    state
        .grants()
        .forEach(it -> {
          var subject = new GrantSubject(it.subjectType(), it.subjectId());
          grants.put(
              subject, new Grant(subject, it.role(), new UserId(it.grantedBy()), it.grantedAt()));
        });
    snapshotVersion = state.currentSnapshotVersion();
    stateBytes = state.stateBytes();
    projectionStatus = state.projectionStatus();
    lastEditedAt = state.lastEditedAt();
    thumbnailKey = state.thumbnailKey();
    deletedAt = state.deletedAt();
    createdAt = state.createdAt();
    updatedAt = state.updatedAt();
    version = state.version();
  }

  public static Validation<Seq<InvalidInput>, CanvasDocument> validateThenCreate(
      DocumentId id, WorkspaceId workspaceId, String title, UserId owner, Instant now) {
    return DocumentTitle.validateThenCreate(title)
        .map(it -> create(id, workspaceId, it, owner, now))
        .mapError(io.vavr.collection.List::of);
  }

  private static CanvasDocument create(
      DocumentId id, WorkspaceId workspaceId, DocumentTitle title, UserId owner, Instant now) {
    return new CanvasDocument(
        new State(
            id.value(),
            workspaceId.value(),
            title.value(),
            owner.value(),
            Set.of(),
            0,
            0,
            ProjectionStatus.OK,
            now,
            null,
            null,
            now,
            now,
            null));
  }

  /** Reads back what {@link #state()} returned. */
  public static CanvasDocument restore(State state) {
    return new CanvasDocument(state);
  }

  /** A new document with the same content. Only the new owner has access. */
  public CanvasDocument copy(DocumentId newId, UserId newOwner, Instant now) {
    var copy = create(newId, workspaceId, title.forCopy(), newOwner, now);
    copy.snapshotVersion = snapshotVersion == 0 ? 0 : 1;
    copy.stateBytes = stateBytes;
    copy.projectionStatus = projectionStatus;
    return copy;
  }

  public Either<CanvasError, Void> rename(String newTitle, Instant now) {
    return DocumentTitle.validateThenCreate(newTitle)
        .toEither()
        .<CanvasError>mapLeft(error -> new InvalidRequest(List.of(error)))
        .map(it -> {
          title = it;
          updatedAt = now;
          return null;
        });
  }

  /** Grants that stay the same keep who gave them, and when. */
  public Either<CanvasError, Void> replaceGrants(
      Map<GrantSubject, GrantRole> wanted, int max, UserId by, Instant now) {
    if (wanted.containsKey(GrantSubject.user(owner))) {
      return Either.left(new OwnerAccessFixed(id));
    }
    if (wanted.size() > max) {
      return Either.left(new TooManyGrants(max));
    }
    grants.keySet().retainAll(wanted.keySet());
    wanted.forEach((subject, role) -> {
      var existing = grants.get(subject);
      if (existing == null || existing.role() != role) {
        grants.put(subject, new Grant(subject, role, by, now));
      }
    });
    updatedAt = now;
    return Either.right(null);
  }

  /** The old owner becomes an editor. */
  public Either<CanvasError, Void> transferOwnership(UserId newOwner, int max, Instant now) {
    if (newOwner.equals(owner)) {
      return Either.right(null);
    }
    var hadGrant = grants.containsKey(GrantSubject.user(newOwner));
    if (!hadGrant && grants.size() >= max) {
      return Either.left(new TooManyGrants(max));
    }
    grants.remove(GrantSubject.user(newOwner));
    var old = GrantSubject.user(owner);
    grants.put(old, new Grant(old, GrantRole.EDITOR, newOwner, now));
    owner = newOwner;
    updatedAt = now;
    return Either.right(null);
  }

  /**
   * Someone left the workspace. What was granted after that is for when they came back.
   *
   * @return whether anything changed
   */
  public boolean forget(UserId user, Instant leftAt) {
    return grants
        .values()
        .removeIf(
            it -> it.subject().equals(GrantSubject.user(user)) && !it.grantedAt().isAfter(leftAt));
  }

  /** Whether a snapshot can be stored, before the work of preparing it. */
  public Either<CanvasError, Void> checkSnapshot(long baseVersion, long bytes, long hardLimit) {
    if (bytes > hardLimit) {
      return Either.left(new StateTooLarge(bytes, hardLimit));
    }
    return baseVersion == snapshotVersion
        ? Either.right(null)
        : Either.left(new StaleBaseVersion(snapshotVersion));
  }

  /** Returns the version of the new snapshot. */
  public Either<CanvasError, Long> recordSnapshot(
      long baseVersion, long bytes, ProjectionStatus projection, Instant now) {
    if (baseVersion != snapshotVersion) {
      return Either.left(new StaleBaseVersion(snapshotVersion));
    }
    snapshotVersion++;
    stateBytes = bytes;
    projectionStatus = projection;
    lastEditedAt = now;
    updatedAt = now;
    return Either.right(snapshotVersion);
  }

  public void delete(Instant now) {
    deletedAt = now;
    updatedAt = now;
  }

  public void setThumbnail(String key) {
    thumbnailKey = key;
  }

  public Optional<String> thumbnailKey() {
    return Optional.ofNullable(thumbnailKey);
  }

  public DocumentId id() {
    return id;
  }

  public WorkspaceId workspaceId() {
    return workspaceId;
  }

  public DocumentTitle title() {
    return title;
  }

  public UserId owner() {
    return owner;
  }

  public List<Grant> grants() {
    return List.copyOf(grants.values());
  }

  public long snapshotVersion() {
    return snapshotVersion;
  }

  public long stateBytes() {
    return stateBytes;
  }

  public Instant lastEditedAt() {
    return lastEditedAt;
  }

  public boolean isDeleted() {
    return deletedAt != null;
  }

  public State state() {
    return new State(
        id.value(),
        workspaceId.value(),
        title.value(),
        owner.value(),
        grants.values().stream()
            .map(it ->
                new GrantState(
                    it.subject().type(),
                    it.subject().id(),
                    it.role(),
                    it.grantedBy().value(),
                    it.grantedAt()))
            .collect(Collectors.toCollection(LinkedHashSet::new)),
        snapshotVersion,
        stateBytes,
        projectionStatus,
        lastEditedAt,
        thumbnailKey,
        deletedAt,
        createdAt,
        updatedAt,
        version);
  }
}
