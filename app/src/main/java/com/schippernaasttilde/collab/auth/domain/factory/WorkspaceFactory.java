package com.schippernaasttilde.collab.auth.domain.factory;

import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.model.Workspace;
import com.schippernaasttilde.collab.auth.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
import java.time.Clock;
import org.jmolecules.ddd.annotation.Factory;

/** Gives a new workspace its id and time. */
@Factory
public class WorkspaceFactory {

  private final IdGenerator ids;
  private final Clock clock;

  public WorkspaceFactory(IdGenerator ids, Clock clock) {
    this.ids = ids;
    this.clock = clock;
  }

  public Validation<Seq<InvalidInput>, Workspace> create(String name, String slug, UserId creator) {
    return Workspace.validateThenCreate(
        new WorkspaceId(ids.next()), name, slug, creator, clock.instant());
  }
}
