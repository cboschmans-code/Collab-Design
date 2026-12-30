package com.schippernaasttilde.collab.auth.application.port.in;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@UseCase
public interface QuerySessions {

  /** Last used first. */
  List<SessionView> listSessions(UUID userId);

  record SessionView(UUID id, Instant createdAt, Instant lastUsedAt, String userAgent) {}
}
