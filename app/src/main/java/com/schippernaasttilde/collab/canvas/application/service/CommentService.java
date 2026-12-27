package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.DocumentAccessLevel;
import com.schippernaasttilde.collab.canvas.application.port.in.CanvasFailure;
import com.schippernaasttilde.collab.canvas.application.port.in.ManageComments;
import com.schippernaasttilde.collab.canvas.application.port.in.ResolveAccess;
import com.schippernaasttilde.collab.canvas.application.port.out.CommentQueries;
import com.schippernaasttilde.collab.canvas.application.port.out.SyncNotifier;
import com.schippernaasttilde.collab.canvas.application.view.CommentThreadView;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.CommentNotFound;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidRequest;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.Comment;
import com.schippernaasttilde.collab.canvas.domain.model.CommentAnchor;
import com.schippernaasttilde.collab.canvas.domain.model.CommentBody;
import com.schippernaasttilde.collab.canvas.domain.model.CommentId;
import com.schippernaasttilde.collab.canvas.domain.model.CommentThread;
import com.schippernaasttilde.collab.canvas.domain.model.PageId;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.repository.CommentThreadRepository;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import com.schippernaasttilde.collab.shared.transaction.UseCaseTransaction;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

public class CommentService implements ManageComments {

  private final CommentThreadRepository threads;
  private final CommentQueries queries;
  private final DocumentGate gate;
  private final ResolveAccess access;
  private final DocumentAnnouncer announcer;
  private final SyncNotifier sync;
  private final IdGenerator ids;
  private final Clock clock;

  public CommentService(
      CommentThreadRepository threads,
      CommentQueries queries,
      DocumentGate gate,
      ResolveAccess access,
      DocumentAnnouncer announcer,
      SyncNotifier sync,
      IdGenerator ids,
      Clock clock) {
    this.threads = threads;
    this.queries = queries;
    this.gate = gate;
    this.access = access;
    this.announcer = announcer;
    this.sync = sync;
    this.ids = ids;
    this.clock = clock;
  }

  @Override
  public Either<CanvasFailure, List<CommentThreadView>> list(
      UUID userId, UUID documentId, Boolean resolved, UUID after, int limit) {
    return gate.viewable(userId, documentId)
        .map(it -> queries.threads(documentId, resolved, after, limit))
        .mapLeft(CanvasFailures::of);
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, CommentThreadView> create(NewThread it) {
    return gate.viewable(it.userId(), it.documentId())
        .flatMap(found ->
            Validation.combine(
                    PageId.validateThenCreate(it.pageId()),
                    CommentAnchor.validateThenCreate(it.nodeId(), it.x(), it.y()),
                    CommentBody.validateThenCreate(it.body()))
                .ap((page, anchor, body) -> start(found, page, anchor, body))
                .toEither()
                .<CanvasError>mapLeft(errors -> new InvalidRequest(errors.toJavaList()))
                .map(thread -> {
                  save(thread);
                  announce(found.document(), thread, thread.comments().getFirst());
                  return view(thread);
                }))
        .mapLeft(CanvasFailures::of);
  }

  /** To who is mentioned or takes part in the thread, and can open the document. */
  private void announce(CanvasDocument document, CommentThread thread, Comment comment) {
    var people = new HashSet<>(thread.participants());
    people.addAll(comment.body().mentioned());
    people.remove(comment.author());
    var audience =
        access
            .accessOf(people.stream().map(UserId::value).toList(), document.id().value())
            .entrySet()
            .stream()
            .filter(it -> it.getValue() != DocumentAccessLevel.NONE)
            .map(Map.Entry::getKey)
            .toList();
    announcer.commented(document, thread, comment, audience);
  }

  private CommentThread start(
      DocumentGate.Access access, PageId page, CommentAnchor anchor, CommentBody body) {
    var now = clock.instant();
    return new CommentThread(
        new CommentId(ids.next()),
        access.document().workspaceId(),
        access.document().id(),
        page,
        anchor,
        access.user(),
        now,
        null,
        null,
        List.of(new Comment(new CommentId(ids.next()), access.user(), body, now, null, null)));
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, CommentThreadView.CommentView> reply(
      UUID userId, UUID threadId, String text) {
    return find(userId, threadId)
        .flatMap(it ->
            body(text)
                .flatMap(body ->
                    it.thread()
                        .reply(
                            new CommentId(ids.next()), it.access().user(), body, clock.instant()))
                .map(comment -> {
                  save(it.thread());
                  announce(it.access().document(), it.thread(), comment);
                  return view(comment);
                }))
        .mapLeft(CanvasFailures::of);
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, Void> edit(UUID userId, UUID threadId, UUID commentId, String text) {
    return change(
            userId,
            threadId,
            it ->
                body(text)
                    .flatMap(body ->
                        it.thread()
                            .edit(
                                new CommentId(commentId),
                                it.access().user(),
                                body,
                                clock.instant())))
        .mapLeft(CanvasFailures::of);
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, Void> delete(UUID userId, UUID threadId, UUID commentId) {
    return change(
            userId,
            threadId,
            it -> it.thread().delete(new CommentId(commentId), it.access().user(), clock.instant()))
        .mapLeft(CanvasFailures::of);
  }

  @Override
  @UseCaseTransaction
  public Either<CanvasFailure, Void> setResolved(UUID userId, UUID threadId, boolean resolved) {
    return change(
            userId,
            threadId,
            it ->
                it.thread()
                    .setResolved(
                        resolved, it.access().user(), it.access().level(), clock.instant()))
        .mapLeft(CanvasFailures::of);
  }

  private record Found(CommentThread thread, DocumentGate.Access access) {}

  private Either<CanvasError, Found> find(UUID userId, UUID threadId) {
    var id = new CommentId(threadId);
    return threads
        .findAndLock(id)
        .filter(it -> !it.isGone())
        .flatMap(it ->
            gate.viewable(userId, it.documentId().value())
                .map(access -> new Found(it, access))
                .toJavaOptional())
        .<Either<CanvasError, Found>>map(Either::right)
        .orElseGet(() -> Either.left(new CommentNotFound(id)));
  }

  private Either<CanvasError, Void> change(
      UUID userId, UUID threadId, Function<Found, Either<CanvasError, Void>> action) {
    return find(userId, threadId)
        .flatMap(it ->
            action
                .apply(it)
                .map(ok -> {
                  save(it.thread());
                  return null;
                }));
  }

  private void save(CommentThread thread) {
    threads.save(thread);
    sync.commentChanged(thread.documentId().value(), thread.id().value());
  }

  private static Either<CanvasError, CommentBody> body(String text) {
    return CommentBody.validateThenCreate(text)
        .toEither()
        .mapLeft(error -> new InvalidRequest(List.of(error)));
  }

  private static CommentThreadView view(CommentThread it) {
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
        it.comments().stream().map(CommentService::view).toList());
  }

  private static CommentThreadView.CommentView view(Comment it) {
    return new CommentThreadView.CommentView(
        it.id().value(), it.author().value(), it.body().value(), it.createdAt(), it.editedAt());
  }
}
