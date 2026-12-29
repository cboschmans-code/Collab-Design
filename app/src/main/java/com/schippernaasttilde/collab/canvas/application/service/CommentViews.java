package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.application.view.CommentThreadView;
import com.schippernaasttilde.collab.canvas.domain.model.Comment;
import com.schippernaasttilde.collab.canvas.domain.model.CommentThread;

final class CommentViews {

  private CommentViews() {}

  static CommentThreadView view(CommentThread it) {
    return new CommentThreadView(
        it.id().value(),
        it.page().value(),
        it.anchor().nodeId(),
        it.anchor().x(),
        it.anchor().y(),
        it.startedBy().value(),
        it.createdAt(),
        null,
        null,
        it.comments().stream().map(CommentViews::view).toList());
  }

  static CommentThreadView.CommentView view(Comment it) {
    return new CommentThreadView.CommentView(
        it.id().value(), it.author().value(), it.body().value(), it.createdAt(), it.editedAt());
  }
}
