package com.schippernaasttilde.collab.assets.application.port.out;

import com.schippernaasttilde.collab.assets.domain.model.Owner;
import java.util.UUID;

/** Asks the module that owns the channel or document. */
public interface OwnerAccess {

  boolean canRead(UUID userId, Owner owner);

  boolean canUpload(UUID userId, Owner owner);
}
