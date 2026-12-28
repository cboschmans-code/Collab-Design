package com.schippernaasttilde.collab.canvas.domain.factory;

import com.schippernaasttilde.collab.canvas.domain.error.CanvasError.InvalidInput;
import com.schippernaasttilde.collab.canvas.domain.model.CanvasDocument;
import com.schippernaasttilde.collab.canvas.domain.model.DocumentId;
import com.schippernaasttilde.collab.canvas.domain.model.UserId;
import com.schippernaasttilde.collab.canvas.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
import java.time.Clock;
import org.jmolecules.ddd.annotation.Factory;

/** Gives a new document its id and time. */
@Factory
public class CanvasDocumentFactory {

  private final IdGenerator ids;
  private final Clock clock;

  public CanvasDocumentFactory(IdGenerator ids, Clock clock) {
    this.ids = ids;
    this.clock = clock;
  }

  public Validation<Seq<InvalidInput>, CanvasDocument> create(
      WorkspaceId workspaceId, String title, UserId owner) {
    return CanvasDocument.validateThenCreate(
        new DocumentId(ids.next()), workspaceId, title, owner, clock.instant());
  }

  public CanvasDocument copy(CanvasDocument original, UserId owner) {
    return original.copy(new DocumentId(ids.next()), owner, clock.instant());
  }
}
