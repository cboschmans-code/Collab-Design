package com.schippernaasttilde.collab.auth.testing;

import com.schippernaasttilde.collab.auth.domain.model.EmailAddress;
import com.schippernaasttilde.collab.auth.domain.model.IdentityLink;
import com.schippernaasttilde.collab.auth.domain.model.User;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.repository.UserRepository;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public class InMemoryUsers implements UserRepository {

  private final Map<UserId, User.State> users = new HashMap<>();

  @Override
  public Optional<User> findById(UserId id) {
    return Optional.ofNullable(users.get(id)).map(User::restore);
  }

  @Override
  public Optional<User> findByIdentityForUpdate(IdentityLink identity) {
    return users.values().stream()
        .filter(it -> it.idpIssuer().equals(identity.issuer()))
        .filter(it -> it.idpSubject().equals(identity.subject()))
        .findFirst()
        .map(User::restore);
  }

  @Override
  public Optional<User> findByEmail(EmailAddress email) {
    return users.values().stream()
        .filter(it -> it.email().equals(email.value()))
        .findFirst()
        .map(User::restore);
  }

  @Override
  public boolean isEmailInUse(EmailAddress email) {
    return users.values().stream().anyMatch(it -> it.email().equals(email.value()));
  }

  @Override
  public void save(User user) {
    users.put(user.id(), user.state());
  }
}
