package com.schippernaasttilde.collab.messaging.domain.model;

import java.util.Collection;
import org.jmolecules.ddd.annotation.ValueObject;

/** The same for the same set of people, whoever starts the DM. */
@ValueObject
public record DmKey(String value) {

  public static DmKey of(Collection<UserId> members) {
    return new DmKey(
        members.stream()
            .map(it -> it.value().toString())
            .distinct()
            .sorted()
            .collect(java.util.stream.Collectors.joining(",")));
  }
}
