package com.schippernaasttilde.collab.assets.domain.model;

import java.util.UUID;
import org.jmolecules.ddd.annotation.ValueObject;

/** Where an original is in object storage. */
@ValueObject
public record ObjectKey(String value) {

  /** Where the browser writes. Its upload URL still works after the scan, so never read from it. */
  public static ObjectKey upload(WorkspaceId workspaceId, AssetId assetId) {
    return new ObjectKey(workspaceId.value() + "/" + assetId.value() + "/upload");
  }

  /** Where we copy the upload to. Only that copy is scanned and served. */
  public static ObjectKey stored(WorkspaceId workspaceId, AssetId assetId, UUID copyId) {
    return new ObjectKey(workspaceId.value() + "/" + assetId.value() + "/" + copyId);
  }
}
