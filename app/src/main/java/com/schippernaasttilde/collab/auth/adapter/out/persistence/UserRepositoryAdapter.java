package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.domain.model.EmailAddress;
import com.schippernaasttilde.collab.auth.domain.model.IdentityLink;
import com.schippernaasttilde.collab.auth.domain.model.User;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.repository.UserRepository;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

@Component
class UserRepositoryAdapter implements UserRepository {

  private final JpaUsers users;
  private final UserMapper mapper;
  private final JdbcClient jdbc;

  UserRepositoryAdapter(JpaUsers users, UserMapper mapper, JdbcClient jdbc) {
    this.users = users;
    this.mapper = mapper;
    this.jdbc = jdbc;
  }

  @Override
  public Optional<User> findById(UserId id) {
    return users.findById(id.value()).map(mapper::toState).map(User::restore);
  }

  @Override
  public Optional<User> findByIdentityForUpdate(IdentityLink identity) {
    return findAndLock(identity)
        .or(() -> {
          // There is no row to lock yet. Whoever else signs in for the first time as the same
          // person, in another tab, waits here and then finds the user.
          jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:identity, 0))")
              .param("identity", "auth.users " + identity.issuer() + " " + identity.subject())
              .query((row, number) -> number)
              .list();
          return findAndLock(identity);
        })
        .map(mapper::toState)
        .map(User::restore);
  }

  private Optional<UserEntity> findAndLock(IdentityLink identity) {
    return users.findByIdpIssuerAndIdpSubject(identity.issuer(), identity.subject());
  }

  @Override
  public Optional<User> findByEmail(EmailAddress email) {
    return users.findByEmail(email.value()).map(mapper::toState).map(User::restore);
  }

  @Override
  public boolean isEmailInUse(EmailAddress email) {
    return users.existsByEmail(email.value());
  }

  @Override
  public void save(User user) {
    users.save(mapper.toEntity(user.state()));
  }
}
