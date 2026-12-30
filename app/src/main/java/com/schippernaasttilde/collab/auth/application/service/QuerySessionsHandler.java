package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.in.QuerySessions;
import com.schippernaasttilde.collab.auth.domain.model.Session;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.repository.SessionRepository;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

public class QuerySessionsHandler implements QuerySessions {

  private final SessionRepository sessions;

  public QuerySessionsHandler(SessionRepository sessions) {
    this.sessions = sessions;
  }

  @Override
  public List<SessionView> listSessions(UUID userId) {
    return sessions.findByUser(new UserId(userId)).stream()
        .map(Session::state)
        .map(it -> new SessionView(it.id(), it.createdAt(), it.lastUsedAt(), it.userAgent()))
        .sorted(Comparator.comparing(SessionView::lastUsedAt).reversed())
        .toList();
  }
}
