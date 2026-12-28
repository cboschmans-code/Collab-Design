package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.port.out.CommentRecord;
import com.schippernaasttilde.collab.canvas.application.port.out.CommentThreadRecord;
import com.schippernaasttilde.collab.canvas.domain.model.CommentThread;

/** Between the domain and a stored record. Written by hand: this layer uses no MapStruct. */
final class CommentThreadRecordMapper {

  private CommentThreadRecordMapper() {}

  static CommentThreadRecord toRecord(CommentThread thread) {
    var state = thread.state();
    return new CommentThreadRecord(
        state.id(),
        state.workspaceId(),
        state.documentId(),
        state.pageId(),
        state.nodeId(),
        state.x(),
        state.y(),
        state.startedBy(),
        state.createdAt(),
        state.resolvedAt(),
        state.resolvedBy(),
        state.comments().stream().map(CommentThreadRecordMapper::toRecord).toList());
  }

  private static CommentRecord toRecord(CommentThread.CommentState comment) {
    return new CommentRecord(
        comment.id(),
        comment.authorId(),
        comment.body(),
        comment.createdAt(),
        comment.editedAt(),
        comment.deletedAt());
  }

  static CommentThread toDomain(CommentThreadRecord stored) {
    return CommentThread.restore(
        new CommentThread.State(
            stored.id(),
            stored.workspaceId(),
            stored.documentId(),
            stored.pageId(),
            stored.nodeId(),
            stored.x(),
            stored.y(),
            stored.startedBy(),
            stored.createdAt(),
            stored.resolvedAt(),
            stored.resolvedBy(),
            stored.comments().stream().map(CommentThreadRecordMapper::toDomain).toList()));
  }

  private static CommentThread.CommentState toDomain(CommentRecord stored) {
    return new CommentThread.CommentState(
        stored.id(),
        stored.authorId(),
        stored.body(),
        stored.createdAt(),
        stored.editedAt(),
        stored.deletedAt());
  }
}
