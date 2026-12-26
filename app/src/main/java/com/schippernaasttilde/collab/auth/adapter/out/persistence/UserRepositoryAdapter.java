package com.schippernaasttilde.collab.auth.adapter.out.persistence;

import com.schippernaasttilde.collab.auth.domain.model.EmailAddress;
import com.schippernaasttilde.collab.auth.domain.model.IdentityLink;
import com.schippernaasttilde.collab.auth.domain.model.User;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.repository.UserRepository;
import java.util.Optional;
import org.springframework.stereotype.Component;

@Component
class UserRepositoryAdapter implements UserRepository {

  private final JpaUsers users;
  private final UserMapper mapper;

  UserRepositoryAdapter(JpaUsers users, UserMapper mapper) {
    this.users = users;
    this.mapper = mapper;
  }

  @Override
  public Optional<User> findById(UserId id) {
    return users.findById(id.value()).map(mapper::toState).map(User::restore);
  }

  @Override
  public Optional<User> findByIdentityForUpdate(IdentityLink identity) {
    return users
        .findByIdpIssuerAndIdpSubject(identity.issuer(), identity.subject())
        .map(mapper::toState)
        .map(User::restore);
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
