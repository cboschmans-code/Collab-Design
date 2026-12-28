package com.schippernaasttilde.collab.auth.domain.factory;

import com.schippernaasttilde.collab.auth.domain.model.RefreshTokenHash;
import com.schippernaasttilde.collab.auth.domain.model.Session;
import com.schippernaasttilde.collab.auth.domain.model.SessionId;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.service.RandomTokens;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import java.time.Clock;
import org.jmolecules.ddd.annotation.Factory;

/** Gives a new session its id, time and first refresh token, and encrypts its tokens. */
@Factory
public class SessionFactory {

  private final TokenCipher cipher;
  private final IdGenerator ids;
  private final Clock clock;

  public SessionFactory(TokenCipher cipher, IdGenerator ids, Clock clock) {
    this.cipher = cipher;
    this.ids = ids;
    this.clock = clock;
  }

  /**
   * @param token for the browser. Never log it.
   */
  public record Started(Session session, String token) {
    @Override
    public String toString() {
      return "Started[...]";
    }
  }

  public Started start(
      UserId userId, String userAgent, String identitySession, String identityToken) {
    var id = new SessionId(ids.next());
    var token = RandomTokens.next();
    var session =
        Session.start(
            id,
            userId,
            userAgent,
            identitySession,
            cipher.encrypt(identityToken, id),
            RefreshTokenHash.of(token),
            cipher.encrypt(token, id),
            clock.instant());
    return new Started(session, token);
  }
}
