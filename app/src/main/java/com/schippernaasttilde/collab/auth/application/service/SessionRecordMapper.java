package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.out.SessionRecord;
import com.schippernaasttilde.collab.auth.domain.model.Session;

/** Between an aggregate and its stored record. Written by hand: this layer uses no MapStruct. */
final class SessionRecordMapper {

  private SessionRecordMapper() {}

  static SessionRecord toRecord(Session session) {
    var state = session.state();
    return new SessionRecord(
        state.id(),
        state.userId(),
        state.userAgent(),
        state.identitySession(),
        state.identityToken(),
        state.identityCheckedAt(),
        state.currentHash(),
        state.currentToken(),
        state.retired(),
        state.createdAt(),
        state.lastUsedAt(),
        state.version());
  }

  static Session toDomain(SessionRecord stored) {
    return Session.restore(
        new Session.State(
            stored.id(),
            stored.userId(),
            stored.userAgent(),
            stored.identitySession(),
            stored.identityToken(),
            stored.identityCheckedAt(),
            stored.currentHash(),
            stored.currentToken(),
            stored.retired(),
            stored.createdAt(),
            stored.lastUsedAt(),
            stored.version()));
  }
}
