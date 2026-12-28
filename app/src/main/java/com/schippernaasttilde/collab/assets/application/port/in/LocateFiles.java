package com.schippernaasttilde.collab.assets.application.port.in;

import com.schippernaasttilde.collab.assets.OwnerType;
import com.schippernaasttilde.collab.assets.StoredFile;
import com.schippernaasttilde.collab.shared.usecase.UseCase;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Only of files that can be downloaded. */
@UseCase
public interface LocateFiles {

  List<StoredFile> ownedBy(OwnerType ownerType, UUID ownerId, Collection<UUID> assetIds);

  List<StoredFile> readableBy(UUID userId, Collection<UUID> assetIds);
}
