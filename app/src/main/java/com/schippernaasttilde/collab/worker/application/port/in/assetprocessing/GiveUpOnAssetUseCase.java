package com.schippernaasttilde.collab.worker.application.port.in.assetprocessing;

import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.util.UUID;

/** Reports that there will be no result, so that nobody waits for it. */
@UseCase
public interface GiveUpOnAssetUseCase {

  void handle(GiveUpOnAsset command);

  record GiveUpOnAsset(UUID workspaceId, UUID assetId, UUID ownerId) {}
}
