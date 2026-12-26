package com.schippernaasttilde.collab.auth.domain.repository;

import com.schippernaasttilde.collab.auth.domain.model.EmailAddress;
import com.schippernaasttilde.collab.auth.domain.model.IdentityLink;
import com.schippernaasttilde.collab.auth.domain.model.User;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import java.util.Optional;
import org.jmolecules.ddd.annotation.Repository;

@Repository
public interface UserRepository {

  Optional<User> findById(UserId id);

  /**
   * Keeps others from changing this user until the transaction ends: someone can sign in from
   * several tabs at once.
   */
  Optional<User> findByIdentityForUpdate(IdentityLink identity);

  Optional<User> findByEmail(EmailAddress email);

  boolean isEmailInUse(EmailAddress email);

  void save(User user);
}
