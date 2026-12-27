package com.schippernaasttilde.collab.assets.adapter.out.modules;

import com.schippernaasttilde.collab.assets.AssetAccessPolicy;
import com.schippernaasttilde.collab.assets.OwnerType;
import com.schippernaasttilde.collab.assets.application.port.out.OwnerAccess;
import com.schippernaasttilde.collab.auth.WorkspaceDirectory;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import org.springframework.stereotype.Component;

/** Asks the policy of the module that owns the channel or document. Avatars have no such module. */
@Component
class PolicyOwnerAccess implements OwnerAccess {

  private final Map<OwnerType, AssetAccessPolicy> policies = new EnumMap<>(OwnerType.class);
  private final WorkspaceDirectory directory;

  PolicyOwnerAccess(List<AssetAccessPolicy> policies, WorkspaceDirectory directory) {
    policies.forEach(it -> this.policies.put(it.ownerType(), it));
    this.directory = directory;
  }

  @Override
  public boolean canRead(UUID userId, OwnerType ownerType, UUID ownerId) {
    return switch (ownerType) {
      case USER -> userId.equals(ownerId) || directory.shareWorkspace(userId, ownerId);
      case CHANNEL, DOCUMENT -> ask(ownerType, it -> it.canRead(userId, ownerId));
    };
  }

  @Override
  public boolean canUpload(UUID userId, OwnerType ownerType, UUID ownerId) {
    return switch (ownerType) {
      case USER -> userId.equals(ownerId);
      case CHANNEL, DOCUMENT -> ask(ownerType, it -> it.canUpload(userId, ownerId));
    };
  }

  /** No policy means no access, until messaging and canvas supply theirs. */
  private boolean ask(OwnerType type, Predicate<AssetAccessPolicy> question) {
    var policy = policies.get(type);
    return policy != null && question.test(policy);
  }
}
