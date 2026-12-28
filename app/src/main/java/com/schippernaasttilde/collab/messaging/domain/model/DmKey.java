package com.schippernaasttilde.collab.messaging.domain.model;

import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput;
import com.schippernaasttilde.collab.messaging.domain.error.MessagingError.InvalidInput.InvalidDmMembers;
import io.vavr.control.Validation;
import java.util.Collection;
import java.util.HashSet;
import org.jmolecules.ddd.annotation.ValueObject;

/** The same for the same set of people, whoever starts the DM. */
@ValueObject
public record DmKey(String value) {

  public DmKey {
    if (value.isBlank()) {
      throw new IllegalArgumentException("A DM has members");
    }
  }

  /**
   * @param members with the one who starts it
   */
  public static Validation<InvalidInput, DmKey> validateThenCreate(
      Collection<UserId> members, int maxMembers) {
    var count = new HashSet<>(members).size();
    return count >= 2 && count <= maxMembers
        ? Validation.valid(of(members))
        : Validation.invalid(new InvalidDmMembers(count, maxMembers));
  }

  private static DmKey of(Collection<UserId> members) {
    return new DmKey(
        members.stream()
            .map(it -> it.value().toString())
            .distinct()
            .sorted()
            .collect(java.util.stream.Collectors.joining(",")));
  }
}
