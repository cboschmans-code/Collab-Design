package com.schippernaasttilde.collab.assets;

import java.util.UUID;
import org.springframework.modulith.events.Externalized;

@Externalized("collab.assets.v1::#{#this.assetId()}")
public record AssetDeleted(UUID workspaceId, UUID assetId, String objectKey, UUID actorId) {}
