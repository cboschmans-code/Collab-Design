package com.schippernaasttilde.collab.canvas.domain.model;

import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.CommentNotFound;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.NotPermitted;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.ThreadResolved;
import io.vavr.control.Either;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.jmolecules.ddd.annotation.AggregateRoot;
import org.jmolecules.ddd.annotation.Identity;

/** Comments about one place in a document. Gone when all of them are deleted. */
@AggregateRoot
public final class CommentThread {

  /**
   * Plain values, for storing a thread and reading it back.
   *
   * @param nodeId null for a point on the page
   * @param resolvedAt null for an open thread, like resolvedBy
   * @param comments also the deleted ones, oldest first
   */
  public record State(
      UUID id,
      UUID workspaceId,
      UUID documentId,
      String pageId,
      String nodeId,
      double x,
      double y,
      UUID startedBy,
      Instant createdAt,
      Instant resolvedAt,
      UUID resolvedBy,
      List<CommentState> comments) {}

  public record CommentState(
      UUID id,
      UUID authorId,
      String body,
      Instant createdAt,
      Instant editedAt,
      Instant deletedAt) {}

  @Identity private final CommentId id;
  private final WorkspaceId workspaceId;
  private final DocumentId documentId;
  private final PageId page;
  private final CommentAnchor anchor;
  private final UserId startedBy;
  private final Instant createdAt;
  private Instant resolvedAt;
  private UserId resolvedBy;
  private final Map<CommentId, Comment> comments = new LinkedHashMap<>();

  private CommentThread(State state) {
    id = new CommentId(state.id());
    workspaceId = new WorkspaceId(state.workspaceId());
    documentId = new DocumentId(state.documentId());
    page = new PageId(state.pageId());
    anchor = new CommentAnchor(state.nodeId(), state.x(), state.y());
    startedBy = new UserId(state.startedBy());
    createdAt = state.createdAt();
    resolvedAt = state.resolvedAt();
    resolvedBy = state.resolvedBy() == null ? null : new UserId(state.resolvedBy());
    state.comments().stream().map(CommentThread::comment).forEach(it -> comments.put(it.id(), it));
  }

  private static Comment comment(CommentState state) {
    return new Comment(
        new CommentId(state.id()),
        new UserId(state.authorId()),
        new CommentBody(state.body()),
        state.createdAt(),
        state.editedAt(),
        state.deletedAt());
  }

  /** With its first comment. */
  public static CommentThread start(
      CommentId id,
      CanvasDocument document,
      PageId page,
      CommentAnchor anchor,
      UserId by,
      CommentId firstId,
      CommentBody body,
      Instant now) {
    return new CommentThread(
        new State(
            id.value(),
            document.workspaceId().value(),
            document.id().value(),
            page.value(),
            anchor.nodeId(),
            anchor.x(),
            anchor.y(),
            by.value(),
            now,
            null,
            null,
            List.of(new CommentState(firstId.value(), by.value(), body.value(), now, null, null))));
  }

  /** Reads back what {@link #state()} returned. */
  public static CommentThread restore(State state) {
    return new CommentThread(state);
  }

  public State state() {
    return new State(
        id.value(),
        workspaceId.value(),
        documentId.value(),
        page.value(),
        anchor.nodeId(),
        anchor.x(),
        anchor.y(),
        startedBy.value(),
        createdAt,
        resolvedAt,
        resolvedBy == null ? null : resolvedBy.value(),
        comments.values().stream()
            .map(it ->
                new CommentState(
                    it.id().value(),
                    it.author().value(),
                    it.body().value(),
                    it.createdAt(),
                    it.editedAt(),
                    it.deletedAt()))
            .toList());
  }

  public Either<CanvasError, Comment> reply(
      CommentId commentId, UserId author, CommentBody body, Instant now) {
    if (resolvedAt != null) {
      return Either.left(new ThreadResolved(id));
    }
    var comment = new Comment(commentId, author, body, now, null, null);
    comments.put(commentId, comment);
    return Either.right(comment);
  }

  public Either<CanvasError, Void> edit(
      CommentId commentId, UserId by, CommentBody body, Instant now) {
    return ownComment(commentId, by)
        .map(it -> {
          if (!it.body().equals(body)) {
            comments.put(commentId, it.edited(body, now));
          }
          return null;
        });
  }

  public Either<CanvasError, Void> delete(CommentId commentId, UserId by, Instant now) {
    return ownComment(commentId, by)
        .map(it -> {
          comments.put(commentId, it.deleted(now));
          return null;
        });
  }

  private Either<CanvasError, Comment> ownComment(CommentId commentId, UserId by) {
    var comment = comments.get(commentId);
    if (comment == null || comment.isDeleted()) {
      return Either.left(new CommentNotFound(commentId));
    }
    return comment.author().equals(by) ? Either.right(comment) : Either.left(new NotPermitted());
  }

  /** Resolving it again keeps who did it first. */
  public Either<CanvasError, Void> setResolved(
      boolean resolved, UserId by, AccessLevel access, Instant now) {
    if (!startedBy.equals(by) && access != AccessLevel.EDIT) {
      return Either.left(new NotPermitted());
    }
    if (resolved != (resolvedAt != null)) {
      resolvedAt = resolved ? now : null;
      resolvedBy = resolved ? by : null;
    }
    return Either.right(null);
  }

  /** Who started it, and everyone whose comments are still there. */
  public Set<UserId> participants() {
    var people = new LinkedHashSet<UserId>();
    people.add(startedBy);
    comments.values().stream()
        .filter(it -> !it.isDeleted())
        .map(Comment::author)
        .forEach(people::add);
    return people;
  }

  public boolean isGone() {
    return comments.values().stream().allMatch(Comment::isDeleted);
  }

  public CommentId id() {
    return id;
  }

  public WorkspaceId workspaceId() {
    return workspaceId;
  }

  public DocumentId documentId() {
    return documentId;
  }

  public PageId page() {
    return page;
  }

  public CommentAnchor anchor() {
    return anchor;
  }

  public UserId startedBy() {
    return startedBy;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public Instant resolvedAt() {
    return resolvedAt;
  }

  public UserId resolvedBy() {
    return resolvedBy;
  }

  /** Also the deleted ones. */
  public List<Comment> comments() {
    return List.copyOf(comments.values());
  }
}
