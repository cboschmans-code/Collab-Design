package com.schippernaasttilde.collab.worker.application.port.out;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

public interface UserDirectory {

  record Person(String name, String timezone) {}

  /** Without those that do not exist. */
  Map<UUID, Person> find(Collection<UUID> userIds);

  default Map<UUID, String> names(Collection<UUID> userIds) {
    return find(userIds).entrySet().stream()
        .collect(Collectors.toMap(Map.Entry::getKey, it -> it.getValue().name()));
  }
}
