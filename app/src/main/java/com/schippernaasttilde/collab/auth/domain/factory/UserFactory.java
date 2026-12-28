package com.schippernaasttilde.collab.auth.domain.factory;

import com.schippernaasttilde.collab.auth.domain.error.AuthError.InvalidInput;
import com.schippernaasttilde.collab.auth.domain.model.IdentityLink;
import com.schippernaasttilde.collab.auth.domain.model.User;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
import java.time.Clock;
import org.jmolecules.ddd.annotation.Factory;

/** Gives a new user their id and time. */
@Factory
public class UserFactory {

  private final IdGenerator ids;
  private final Clock clock;

  public UserFactory(IdGenerator ids, Clock clock) {
    this.ids = ids;
    this.clock = clock;
  }

  public Validation<Seq<InvalidInput>, User> create(
      IdentityLink identity, String email, boolean emailVerified, String displayName) {
    return User.validateThenCreate(
        new UserId(ids.next()), identity, email, emailVerified, displayName, clock.instant());
  }
}
