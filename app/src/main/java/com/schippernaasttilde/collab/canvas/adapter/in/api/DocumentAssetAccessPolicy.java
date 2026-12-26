package com.schippernaasttilde.collab.canvas.adapter.in.api;

import com.schippernaasttilde.collab.assets.AssetAccessPolicy;
import com.schippernaasttilde.collab.assets.OwnerType;
import com.schippernaasttilde.collab.canvas.DocumentAccessLevel;
import com.schippernaasttilde.collab.canvas.application.port.in.ResolveAccess;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Files in a document: who can open it sees them, and who can edit it adds them. */
@Component
class DocumentAssetAccessPolicy implements AssetAccessPolicy {

  private final ResolveAccess access;

  DocumentAssetAccessPolicy(ResolveAccess access) {
    this.access = access;
  }

  @Override
  public OwnerType ownerType() {
    return OwnerType.DOCUMENT;
  }

  @Override
  public boolean canRead(UUID userId, UUID ownerId) {
    return access.accessOf(userId, ownerId) != DocumentAccessLevel.NONE;
  }

  @Override
  public boolean canUpload(UUID userId, UUID ownerId) {
    return access.accessOf(userId, ownerId) == DocumentAccessLevel.EDIT;
  }
}
