package com.schippernaasttilde.collab.assets.application.port.in;

import com.schippernaasttilde.collab.assets.AssetSummary;
import com.schippernaasttilde.collab.assets.AttachmentCheck;
import com.schippernaasttilde.collab.assets.OwnerType;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Backs the module API, in both roles. */
@UseCase
public interface CheckAttachments {

  AttachmentCheck checkAttachable(
      UUID workspaceId, UUID userId, OwnerType ownerType, UUID ownerId, Collection<UUID> assetIds);

  List<AssetSummary> find(Collection<UUID> assetIds);
}
