package com.schippernaasttilde.collab.canvas.adapter.in.web;

import static com.schippernaasttilde.collab.canvas.adapter.in.web.CanvasProblems.valid;

import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.DeleteCommentUseCase;
import com.schippernaasttilde.collab.canvas.application.port.in.DeleteCommentUseCase.DeleteComment;
import com.schippernaasttilde.collab.canvas.application.port.in.EditCommentUseCase;
import com.schippernaasttilde.collab.canvas.application.port.in.EditCommentUseCase.EditComment;
import com.schippernaasttilde.collab.canvas.application.port.in.QueryComments;
import com.schippernaasttilde.collab.canvas.application.port.in.ReplyToThreadUseCase;
import com.schippernaasttilde.collab.canvas.application.port.in.ReplyToThreadUseCase.ReplyToThread;
import com.schippernaasttilde.collab.canvas.application.port.in.ResolveThreadUseCase;
import com.schippernaasttilde.collab.canvas.application.port.in.ResolveThreadUseCase.ResolveThread;
import com.schippernaasttilde.collab.canvas.application.port.in.StartThreadUseCase;
import com.schippernaasttilde.collab.canvas.application.port.in.StartThreadUseCase.StartThread;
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

  private final QueryComments queries;
  private final StartThreadUseCase startThread;
  private final ReplyToThreadUseCase replyToThread;
  private final EditCommentUseCase editComment;
  private final DeleteCommentUseCase deleteComment;
  private final ResolveThreadUseCase resolveThread;

  CommentsController(
      QueryComments queries,
      StartThreadUseCase startThread,
      ReplyToThreadUseCase replyToThread,
      EditCommentUseCase editComment,
      DeleteCommentUseCase deleteComment,
      ResolveThreadUseCase resolveThread) {
    this.queries = queries;
    this.startThread = startThread;
    this.replyToThread = replyToThread;
    this.editComment = editComment;
    this.deleteComment = deleteComment;
    this.resolveThread = resolveThread;
  }

  @Override
  public ResponseEntity<CommentThreadPage> listComments(
      UUID id, Boolean resolved, String cursor, Integer limit) {
    var after =
        cursor == null ? null : Cursors.decode(cursor, 1, it -> UUID.fromString(it.getFirst()));
    var found =
        queries
            .threads(CurrentUser.get().id(), id, resolved, after, limit)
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
        valid(
                StartThread.validateThenCreate(
                    CurrentUser.get().id(),
                    id,
                    request.getPageId(),
                    anchor.getNodeId(),
                    anchor.getX(),
                    anchor.getY(),
                    request.getBody()))
            .flatMap(startThread::handle)
            .getOrElseThrow(CanvasProblems::exception);
    return ResponseEntity.status(HttpStatus.CREATED).body(thread(created));
  }

  @Override
  public ResponseEntity<Comment> replyToComment(UUID threadId, CommentText request) {
    var added =
        valid(ReplyToThread.validateThenCreate(CurrentUser.get().id(), threadId, request.getBody()))
            .flatMap(replyToThread::handle)
            .getOrElseThrow(CanvasProblems::exception);
    return ResponseEntity.status(HttpStatus.CREATED).body(comment(added));
  }

  @Override
  public ResponseEntity<Void> resolveComments(UUID threadId, CommentThreadChange request) {
    return done(
        resolveThread.handle(
            new ResolveThread(CurrentUser.get().id(), threadId, request.getResolved())));
  }

  @Override
  public ResponseEntity<Void> editComment(UUID threadId, UUID commentId, CommentText request) {
    return done(
        valid(
                EditComment.validateThenCreate(
                    CurrentUser.get().id(), threadId, commentId, request.getBody()))
            .flatMap(editComment::handle));
  }

  @Override
  public ResponseEntity<Void> deleteComment(UUID threadId, UUID commentId) {
    return done(
        deleteComment.handle(new DeleteComment(CurrentUser.get().id(), threadId, commentId)));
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
