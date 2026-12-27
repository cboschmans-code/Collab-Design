package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.out.CommentRecord;
import com.schippernaasttilde.collab.canvas.application.port.out.CommentThreadRecord;
import com.schippernaasttilde.collab.canvas.domain.model.Comment;
import com.schippernaasttilde.collab.canvas.domain.model.CommentAnchor;
import com.schippernaasttilde.collab.canvas.domain.model.CommentBody;
import com.schippernaasttilde.collab.canvas.domain.model.CommentId;
import com.schippernaasttilde.collab.canvas.domain.model.CommentThread;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.model.PageId;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;

/** Between the domain and a stored record. Written by hand: this layer uses no MapStruct. */
final class CommentThreadRecordMapper {

  private CommentThreadRecordMapper() {}

  static CommentThreadRecord toRecord(CommentThread thread) {
    return new CommentThreadRecord(
        thread.id().value(),
        thread.workspaceId().value(),
        thread.documentId().value(),
        thread.page().value(),
        thread.anchor().nodeId(),
        thread.anchor().x(),
        thread.anchor().y(),
        thread.startedBy().value(),
        thread.createdAt(),
        thread.resolvedAt(),
        thread.resolvedBy() == null ? null : thread.resolvedBy().value(),
        thread.comments().stream().map(CommentThreadRecordMapper::toRecord).toList());
  }

  private static CommentRecord toRecord(Comment comment) {
    return new CommentRecord(
        comment.id().value(),
        comment.author().value(),
        comment.body().value(),
        comment.createdAt(),
        comment.editedAt(),
        comment.deletedAt());
  }

  static CommentThread toDomain(CommentThreadRecord stored) {
    return new CommentThread(
        new CommentId(stored.id()),
        new WorkspaceId(stored.workspaceId()),
        new DocumentId(stored.documentId()),
        new PageId(stored.pageId()),
        new CommentAnchor(stored.nodeId(), stored.x(), stored.y()),
        new UserId(stored.startedBy()),
        stored.createdAt(),
        stored.resolvedAt(),
        stored.resolvedBy() == null ? null : new UserId(stored.resolvedBy()),
        stored.comments().stream().map(CommentThreadRecordMapper::toDomain).toList());
  }

  private static Comment toDomain(CommentRecord stored) {
    return new Comment(
        new CommentId(stored.id()),
        new UserId(stored.authorId()),
        new CommentBody(stored.body()),
        stored.createdAt(),
        stored.editedAt(),
        stored.deletedAt());
  }
}
