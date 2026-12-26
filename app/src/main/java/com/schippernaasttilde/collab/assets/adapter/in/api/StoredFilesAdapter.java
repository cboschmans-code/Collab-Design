package com.schippernaasttilde.collab.assets.adapter.in.api;

import com.schippernaasttilde.collab.assets.OwnerType;
import com.schippernaasttilde.collab.assets.StoredFile;
import com.schippernaasttilde.collab.assets.StoredFiles;
import com.schippernaasttilde.collab.assets.application.port.in.LocateFiles;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
class StoredFilesAdapter implements StoredFiles {

  private final LocateFiles files;

  StoredFilesAdapter(LocateFiles files) {
    this.files = files;
  }

  @Override
  public List<StoredFile> findOwnedBy(
      OwnerType ownerType, UUID ownerId, Collection<UUID> assetIds) {
    return files.ownedBy(ownerType, ownerId, assetIds);
  }

  @Override
  public List<StoredFile> findReadableBy(UUID userId, Collection<UUID> assetIds) {
    return files.readableBy(userId, assetIds);
  }
}
