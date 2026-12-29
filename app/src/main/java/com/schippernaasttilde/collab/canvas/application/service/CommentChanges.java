package com.schippernaasttilde.collab.canvas.application.service;

import com.schippernaasttilde.collab.canvas.DocumentAccessLevel;
import com.schippernaasttilde.collab.canvas.application.port.in.ResolveAccess;
import com.schippernaasttilde.collab.canvas.application.port.out.SyncNotifier;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError;
import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.CommentNotFound;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.Comment;
import com.schippernaasttilde.collab.canvas.domain.model.CommentId;
import com.schippernaasttilde.collab.canvas.domain.model.CommentThread;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.repository.CommentThreadRepository;
import io.vavr.control.Either;
import java.util.HashSet;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/** What the use cases for comments share. */
public class CommentChanges {

  private final CommentThreadRepository threads;
  private final DocumentGate gate;
  private final ResolveAccess access;
  private final DocumentAnnouncer announcer;
  private final SyncNotifier sync;

  public CommentChanges(
      CommentThreadRepository threads,
      DocumentGate gate,
      ResolveAccess access,
      DocumentAnnouncer announcer,
      SyncNotifier sync) {
    this.threads = threads;
    this.gate = gate;
    this.access = access;
    this.announcer = announcer;
    this.sync = sync;
  }

  record Found(CommentThread thread, DocumentGate.Access access) {}

  Either<CanvasError, Found> find(UUID userId, UUID threadId) {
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

  Either<CanvasError, Void> apply(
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

  void save(CommentThread thread) {
    threads.save(thread);
    sync.commentChanged(thread.documentId().value(), thread.id().value());
  }

  /** To who is mentioned or takes part in the thread, and can open the document. */
  void announce(CanvasDocument document, CommentThread thread, Comment comment) {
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
}
