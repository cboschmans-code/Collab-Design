package com.schippernaasttilde.collab.canvas.adapter.in.web;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.ManageComments;
import com.schippernaasttilde.collab.canvas.application.view.CommentThreadView;
import com.schippernaasttilde.collab.shared.security.CurrentUser;
import com.schippernaasttilde.collab.shared.web.Cursors;
import com.schippernaasttilde.contracts.canvas.api.CommentsApi;
import com.schippernaasttilde.contracts.canvas.model.Comment;
import com.schippernaasttilde.contracts.canvas.model.CommentAnchor;
import com.schippernaasttilde.contracts.canvas.model.CommentText;
import com.schippernaasttilde.contracts.canvas.model.CommentThread;
import com.schippernaasttilde.contracts.canvas.model.CommentThreadChange;
import com.schippernaasttilde.contracts.canvas.model.CommentThreadPage;
import com.schippernaasttilde.contracts.canvas.model.NewCommentThread;
import io.vavr.control.Either;
import java.util.UUID;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("app")
class CommentsController implements CommentsApi {

  private final ManageComments comments;

  CommentsController(ManageComments comments) {
    this.comments = comments;
  }

  @Override
  public ResponseEntity<CommentThreadPage> listComments(
      UUID id, Boolean resolved, String cursor, Integer limit) {
    var after =
        cursor == null ? null : Cursors.decode(cursor, 1, it -> UUID.fromString(it.getFirst()));
    var found =
        comments
            .list(CurrentUser.get().id(), id, resolved, after, limit)
            .getOrElseThrow(CanvasProblems::exception);
    var page = new CommentThreadPage(found.stream().map(CommentsController::thread).toList());
    if (found.size() == limit) {
      page.nextCursor(Cursors.encode(found.getLast().id().toString()));
    }
    return ResponseEntity.ok(page);
  }

  @Override
  public ResponseEntity<CommentThread> createComment(UUID id, NewCommentThread request) {
    var anchor = request.getAnchor();
    var created =
        comments
            .create(
                new ManageComments.NewThread(
                    CurrentUser.get().id(),
                    id,
                    request.getPageId(),
                    anchor.getNodeId(),
                    anchor.getX(),
                    anchor.getY(),
                    request.getBody()))
            .getOrElseThrow(CanvasProblems::exception);
    return ResponseEntity.status(HttpStatus.CREATED).body(thread(created));
  }

  @Override
  public ResponseEntity<Comment> replyToComment(UUID threadId, CommentText request) {
    var added =
        comments
            .reply(CurrentUser.get().id(), threadId, request.getBody())
            .getOrElseThrow(CanvasProblems::exception);
    return ResponseEntity.status(HttpStatus.CREATED).body(comment(added));
  }

  @Override
  public ResponseEntity<Void> resolveComments(UUID threadId, CommentThreadChange request) {
    return done(comments.setResolved(CurrentUser.get().id(), threadId, request.getResolved()));
  }

  @Override
  public ResponseEntity<Void> editComment(UUID threadId, UUID commentId, CommentText request) {
    return done(comments.edit(CurrentUser.get().id(), threadId, commentId, request.getBody()));
  }

  @Override
  public ResponseEntity<Void> deleteComment(UUID threadId, UUID commentId) {
    return done(comments.delete(CurrentUser.get().id(), threadId, commentId));
  }

  private static ResponseEntity<Void> done(Either<CanvasFailure, Void> result) {
    result.getOrElseThrow(CanvasProblems::exception);
    return ResponseEntity.noContent().build();
  }

  private static CommentThread thread(CommentThreadView it) {
    return new CommentThread(
            it.id(),
            it.pageId(),
            new CommentAnchor(it.x(), it.y()).nodeId(it.nodeId()),
            it.startedBy(),
            it.comments().stream().map(CommentsController::comment).toList(),
            it.createdAt())
        .resolvedAt(it.resolvedAt())
        .resolvedBy(it.resolvedBy());
  }

  private static Comment comment(CommentThreadView.CommentView it) {
    return new Comment(it.id(), it.authorId(), it.body(), it.createdAt()).editedAt(it.editedAt());
  }
}
