package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.application.port.out.UserRecord;
import com.schippernaasttilde.collab.auth.application.port.out.UserRecords;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class JpaUserRecords implements UserRecords {

  private final JpaUsers users;
  private final UserMapper mapper;
  private final JdbcClient jdbc;

  JpaUserRecords(JpaUsers users, UserMapper mapper, JdbcClient jdbc) {
    this.users = users;
    this.mapper = mapper;
    this.jdbc = jdbc;
  }

  @Override
  public Optional<UserRecord> findById(UUID id) {
    return users.findById(id).map(mapper::toRecord);
  }

  @Override
  public Optional<UserRecord> findByIdentityForUpdate(String issuer, String subject) {
    return findAndLock(issuer, subject)
        .or(() -> {
          // There is no row to lock yet. Whoever else signs in for the first time as the same
          // person, in another tab, waits here and then finds the user.
          jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:identity, 0))")
              .param("identity", "auth.users " + issuer + " " + subject)
              .query((row, number) -> number)
              .list();
          return findAndLock(issuer, subject);
        })
        .map(mapper::toRecord);
  }

  private Optional<UserEntity> findAndLock(String issuer, String subject) {
    return users.findByIdpIssuerAndIdpSubject(issuer, subject);
  }

  @Override
  public Optional<UserRecord> findByEmail(String email) {
    return users.findByEmail(email).map(mapper::toRecord);
  }

  @Override
  public boolean isEmailInUse(String email) {
    return users.existsByEmail(email);
  }

  @Override
  public void save(UserRecord user) {
    users.save(mapper.toEntity(user));
  }
}
