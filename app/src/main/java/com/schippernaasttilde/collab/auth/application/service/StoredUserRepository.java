package com.schippernaasttilde.collab.auth.application.service;

import com.schippernaasttilde.collab.auth.application.port.out.UserRecords;
import com.schippernaasttilde.collab.auth.domain.model.EmailAddress;
import com.schippernaasttilde.collab.auth.domain.model.IdentityLink;
import com.schippernaasttilde.collab.auth.domain.model.User;
import com.schippernaasttilde.collab.auth.domain.model.UserId;
import com.schippernaasttilde.collab.auth.domain.repository.UserRepository;
import java.util.Optional;

/** Turns stored records into aggregates and back, so that adapters never see the domain. */
public class StoredUserRepository implements UserRepository {

  private final UserRecords records;

  public StoredUserRepository(UserRecords records) {
    this.records = records;
  }

  @Override
  public Optional<User> findById(UserId id) {
    return records.findById(id.value()).map(UserRecordMapper::toDomain);
  }

  @Override
  public Optional<User> findByIdentityForUpdate(IdentityLink identity) {
    return records
        .findByIdentityForUpdate(identity.issuer(), identity.subject())
        .map(UserRecordMapper::toDomain);
  }

  @Override
  public Optional<User> findByEmail(EmailAddress email) {
    return records.findByEmail(email.value()).map(UserRecordMapper::toDomain);
  }

  @Override
  public boolean isEmailInUse(EmailAddress email) {
    return records.isEmailInUse(email.value());
  }

  @Override
  public void save(User user) {
    records.save(UserRecordMapper.toRecord(user));
  }
}
