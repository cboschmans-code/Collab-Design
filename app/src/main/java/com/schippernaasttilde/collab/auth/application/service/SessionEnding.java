package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.domain.model.Session;
import com.schippernaasttilde.collab.auth.domain.repository.SessionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Ends a session, and logs why. */
public class SessionEnding {

  private static final Logger LOG = LoggerFactory.getLogger(SessionEnding.class);

  private final SessionRepository sessions;

  public SessionEnding(SessionRepository sessions) {
    this.sessions = sessions;
  }

  void end(Session session, String reason) {
    sessions.delete(session);
    LOG.info(
        "Session ended: userId={} sessionId={} reason={}",
        session.userId().value(),
        session.id().value(),
        reason);
  }
}
