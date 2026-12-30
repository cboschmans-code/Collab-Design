package com.schippernaasttilde.collab.assets.application.service;

import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure;
import com.schippernaasttilde.collab.assets.application.port.in.AssetFailure.AssetNotFound;
import com.schippernaasttilde.collab.assets.application.port.in.ConfirmUploadUseCase;
import com.schippernaasttilde.collab.assets.application.port.out.AssetMetrics;
import com.schippernaasttilde.collab.assets.application.port.out.ObjectStore;
import com.schippernaasttilde.collab.assets.application.view.AssetView;
import com.schippernaasttilde.collab.assets.domain.error.AssetError;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.UploadIncomplete;
import com.schippernaasttilde.collab.assets.domain.model.Asset;
import com.schippernaasttilde.collab.assets.domain.model.AssetId;
import com.schippernaasttilde.collab.assets.domain.model.ObjectKey;
import com.schippernaasttilde.collab.assets.domain.repository.AssetRepository;
import com.schippernaasttilde.collab.shared.domain.IdGenerator;
import io.vavr.control.Either;
import java.util.OptionalLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class ConfirmUploadHandler implements ConfirmUploadUseCase {

  private static final Logger LOG = LoggerFactory.getLogger(ConfirmUploadHandler.class);

  private final AssetRepository assets;
  private final AssetTransitions transitions;
  private final ObjectStore store;
  private final AssetMetrics metrics;
  private final IdGenerator ids;

  public ConfirmUploadHandler(
      AssetRepository assets,
      AssetTransitions transitions,
      ObjectStore store,
      AssetMetrics metrics,
      IdGenerator ids) {
    this.assets = assets;
    this.transitions = transitions;
    this.store = store;
    this.metrics = metrics;
    this.ids = ids;
  }

  /** Not in a transaction: slow storage would hold on to database connections. */
  @Override
  public Either<AssetFailure, AssetView> handle(ConfirmUpload command) {
    var id = new AssetId(command.assetId());
    var found = assets.findById(id).filter(it -> it.uploadedBy().value().equals(command.userId()));
    if (found.isEmpty()) {
      return Either.left(new AssetNotFound());
    }
    var asset = found.get();
    return switch (asset.status()) {
      case PENDING_UPLOAD -> store(asset).map(AssetViews::view).mapLeft(AssetFailures::of);
      case SCANNING, READY, QUARANTINED, FAILED -> Either.right(AssetViews.view(asset));
      case DELETED -> Either.left(new AssetNotFound());
    };
  }

  private Either<AssetError, Asset> store(Asset asset) {
    var upload = asset.objectKey();
    var copy = ObjectKey.stored(asset.workspaceId(), asset.id(), ids.next());
    var copied = false;
    var confirmed = false;
    try {
      copied = store.copy(upload.value(), copy.value());
      var size = copied ? store.size(copy.value()) : OptionalLong.empty();
      var result =
          size.isEmpty()
              ? Either.<AssetError, Asset>left(new UploadIncomplete(asset.id()))
              : transitions.confirmUpload(asset.id(), size.getAsLong(), copy);
      confirmed = result.isRight();
      result
          .peek(it -> metrics.uploadCompleted(it.state().sizeBytes()))
          .peekLeft(it -> metrics.uploadRefused("incomplete"));
      return result;
    } finally {
      if (confirmed) {
        deleteQuietly(upload);
      } else if (copied) {
        deleteQuietly(copy);
      }
    }
  }

  /** What stays behind is removed when the asset is purged. */
  private void deleteQuietly(ObjectKey key) {
    try {
      store.delete(key.value());
    } catch (RuntimeException e) {
      LOG.warn("Could not delete {} from storage", key.value(), e);
    }
  }
}
