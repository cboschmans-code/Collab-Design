package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.out.UserRecord;
import com.schippernaasttilde.collab.auth.domain.model.User;
import com.schippernaasttilde.collab.auth.domain.model.UserStatus;

/** Between an aggregate and its stored record. Written by hand: this layer uses no MapStruct. */
final class UserRecordMapper {

  private UserRecordMapper() {}

  static UserRecord toRecord(User user) {
    var state = user.state();
    return new UserRecord(
        state.id(),
        state.idpIssuer(),
        state.idpSubject(),
        state.email(),
        state.emailVerified(),
        state.displayName(),
        state.avatarAssetId(),
        state.timezone(),
        state.status().name(),
        state.lastLoginAt(),
        state.createdAt(),
        state.updatedAt(),
        state.version());
  }

  static User toDomain(UserRecord stored) {
    return User.restore(
        new User.State(
            stored.id(),
            stored.idpIssuer(),
            stored.idpSubject(),
            stored.email(),
            stored.emailVerified(),
            stored.displayName(),
            stored.avatarAssetId(),
            stored.timezone(),
            UserStatus.valueOf(stored.status()),
            stored.lastLoginAt(),
            stored.createdAt(),
            stored.updatedAt(),
            stored.version()));
  }
}
