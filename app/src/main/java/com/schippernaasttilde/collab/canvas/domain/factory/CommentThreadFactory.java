package com.schippernaasttilde.collab.canvas.domain.factory;

import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.CommentAnchor;
import com.schippernaasttilde.collab.canvas.domain.model.CommentBody;
import com.schippernaasttilde.collab.canvas.domain.model.CommentId;
import com.schippernaasttilde.collab.canvas.domain.model.CommentThread;
import com.schippernaasttilde.collab.canvas.domain.model.PageId;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import java.time.Clock;
import org.jmolecules.ddd.annotation.Factory;

/** Gives a new thread and its first comment their ids and time. */
@Factory
public class CommentThreadFactory {

  private final IdGenerator ids;
  private final Clock clock;

  public CommentThreadFactory(IdGenerator ids, Clock clock) {
    this.ids = ids;
    this.clock = clock;
  }

  public CommentThread start(
      CanvasDocument document, PageId page, CommentAnchor anchor, UserId by, CommentBody body) {
    return CommentThread.start(
        new CommentId(ids.next()),
        document,
        page,
        anchor,
        by,
        new CommentId(ids.next()),
        body,
        clock.instant());
  }
}
