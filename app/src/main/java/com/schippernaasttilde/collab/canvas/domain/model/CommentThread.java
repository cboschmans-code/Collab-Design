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
import org.jmolecules.ddd.annotation.AggregateRoot;
import org.jmolecules.ddd.annotation.Identity;

/** Comments about one place in a document. Gone when all of them are deleted. */
@AggregateRoot
public final class CommentThread {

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

  /**
   * @param resolvedAt null for an open thread, like resolvedBy
   * @param comments also the deleted ones, oldest first
   */
  public CommentThread(
      CommentId id,
      WorkspaceId workspaceId,
      DocumentId documentId,
      PageId page,
      CommentAnchor anchor,
      UserId startedBy,
      Instant createdAt,
      Instant resolvedAt,
      UserId resolvedBy,
      List<Comment> comments) {
    this.id = id;
    this.workspaceId = workspaceId;
    this.documentId = documentId;
    this.page = page;
    this.anchor = anchor;
    this.startedBy = startedBy;
    this.createdAt = createdAt;
    this.resolvedAt = resolvedAt;
    this.resolvedBy = resolvedBy;
    comments.forEach(it -> this.comments.put(it.id(), it));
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
