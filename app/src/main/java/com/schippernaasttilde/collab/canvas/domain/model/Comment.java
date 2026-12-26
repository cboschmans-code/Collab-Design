package com.schippernaasttilde.collab.canvas.domain.model;

import java.time.Instant;
import org.jmolecules.ddd.annotation.ValueObject;

@ValueObject
public record Comment(
    CommentId id,
    UserId author,
    CommentBody body,
    Instant createdAt,
    Instant editedAt,
    Instant deletedAt) {

  boolean isDeleted() {
    return deletedAt != null;
  }

  Comment edited(CommentBody newBody, Instant now) {
    return new Comment(id, author, newBody, createdAt, now, deletedAt);
  }

  /** Its text stays until retention erases it, because of legal holds. */
  Comment deleted(Instant now) {
    return new Comment(id, author, body, createdAt, editedAt, now);
  }
}
