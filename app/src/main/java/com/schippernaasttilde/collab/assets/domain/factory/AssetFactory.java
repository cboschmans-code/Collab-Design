package com.schippernaasttilde.collab.assets.domain.factory;

import com.schippernaasttilde.collab.assets.domain.error.AssetError.InvalidInput;
import com.schippernaasttilde.collab.assets.domain.model.Asset;
import com.schippernaasttilde.collab.assets.domain.model.AssetId;
import com.schippernaasttilde.collab.assets.domain.model.Owner;
import com.schippernaasttilde.collab.assets.domain.model.UploadPolicy;
import com.schippernaasttilde.collab.assets.domain.model.UserId;
import com.schippernaasttilde.collab.assets.domain.model.WorkspaceId;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import io.vavr.collection.Seq;
import io.vavr.control.Validation;
import java.time.Clock;
import org.jmolecules.ddd.annotation.Factory;

/** Gives a new asset its id and time, and applies the size limit of the settings. */
@Factory
public class AssetFactory {

  private final UploadPolicy policy;
  private final IdGenerator ids;
  private final Clock clock;

  public AssetFactory(UploadPolicy policy, IdGenerator ids, Clock clock) {
    this.policy = policy;
    this.ids = ids;
    this.clock = clock;
  }

  public Validation<Seq<InvalidInput>, Asset> create(
      WorkspaceId workspaceId,
      Owner owner,
      UserId uploader,
      String fileName,
      String contentType,
      long sizeBytes) {
    return Asset.validateThenCreate(
        new AssetId(ids.next()),
        workspaceId,
        owner,
        uploader,
        fileName,
        contentType,
        sizeBytes,
        policy.maxSizeBytes(),
        clock.instant());
  }
}
