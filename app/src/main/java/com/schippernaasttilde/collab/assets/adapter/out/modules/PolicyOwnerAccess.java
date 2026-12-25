package com.schippernaasttilde.collab.assets.adapter.out.modules;

import com.schippernaasttilde.collab.assets.AssetAccessPolicy;
import com.schippernaasttilde.collab.assets.OwnerType;
import com.schippernaasttilde.collab.assets.application.port.out.OwnerAccess;
import com.schippernaasttilde.collab.assets.domain.model.Owner;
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
  public boolean canRead(UUID userId, Owner owner) {
    return switch (owner.kind()) {
      case USER -> userId.equals(owner.id()) || directory.shareWorkspace(userId, owner.id());
      case CHANNEL -> ask(OwnerType.CHANNEL, it -> it.canRead(userId, owner.id()));
      case DOCUMENT -> ask(OwnerType.DOCUMENT, it -> it.canRead(userId, owner.id()));
    };
  }

  @Override
  public boolean canUpload(UUID userId, Owner owner) {
    return switch (owner.kind()) {
      case USER -> userId.equals(owner.id());
      case CHANNEL -> ask(OwnerType.CHANNEL, it -> it.canUpload(userId, owner.id()));
      case DOCUMENT -> ask(OwnerType.DOCUMENT, it -> it.canUpload(userId, owner.id()));
    };
  }

  /** No policy means no access, until messaging and canvas supply theirs. */
  private boolean ask(OwnerType type, Predicate<AssetAccessPolicy> question) {
    var policy = policies.get(type);
    return policy != null && question.test(policy);
  }
}
