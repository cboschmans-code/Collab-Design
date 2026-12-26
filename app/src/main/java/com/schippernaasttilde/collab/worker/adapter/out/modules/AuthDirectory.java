package com.schippernaasttilde.collab.worker.adapter.out.modules;

import com.schippernaasttilde.collab.auth.WorkspaceDirectory;
import com.schippernaasttilde.collab.worker.application.port.out.UserDirectory;
import com.schippernaasttilde.collab.worker.application.port.out.UserDirectory.Person;
import com.schippernaasttilde.collab.worker.application.port.out.WorkspaceMembers;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** In both roles. */
@Component
class AuthDirectory implements WorkspaceMembers, UserDirectory {

  private static final int MAX_USERS = 500;

  private final WorkspaceDirectory directory;

  AuthDirectory(WorkspaceDirectory directory) {
    this.directory = directory;
  }

  @Override
  public boolean isMember(UUID userId, UUID workspaceId) {
    return directory.isMember(userId, workspaceId);
  }

  @Override
  public Optional<String> slugOf(UUID workspaceId) {
    return directory.slugOf(workspaceId);
  }

  @Override
  public Map<UUID, Person> find(Collection<UUID> userIds) {
    var ids = List.copyOf(userIds);
    var found = new HashMap<UUID, Person>();
    for (int i = 0; i < ids.size(); i += MAX_USERS) {
      directory
          .users(ids.subList(i, Math.min(ids.size(), i + MAX_USERS)))
          .forEach(it -> found.put(it.id(), new Person(it.displayName(), it.timezone())));
    }
    return found;
  }
}
