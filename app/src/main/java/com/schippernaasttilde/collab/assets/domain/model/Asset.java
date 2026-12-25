package com.schippernaasttilde.collab.assets.domain.model;

import com.schippernaasttilde.collab.assets.domain.error.AssetError;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.AssetNotReady;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.IllegalTransition;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.InvalidInput;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.ThumbnailNotFound;
import com.schippernaasttilde.collab.assets.domain.error.AssetError.UploadIncomplete;
import com.schippernaasttilde.collab.shared.domain.DomainEvents;
import io.vavr.collection.Seq;
import io.vavr.control.Either;
import io.vavr.control.Validation;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.UUID;
import org.jmolecules.ddd.annotation.AggregateRoot;
import org.jmolecules.ddd.annotation.Identity;

/** One uploaded file. The methods follow the state table in the module doc. */
@AggregateRoot
public final class Asset extends DomainEvents<AssetEvent> {

  /** Plain values, for storing an asset and reading it back. The version is null until then. */
  public record State(
      UUID id,
      UUID workspaceId,
      OwnerKind ownerType,
      UUID ownerId,
      UUID uploadedBy,
      String fileName,
      String contentType,
      long sizeBytes,
      String objectKey,
      Status status,
      ScanStatus scanStatus,
      List<String> thumbnailKeys,
      Integer width,
      Integer height,
      String sha256,
      Instant deletedAt,
      Instant createdAt,
      Instant updatedAt,
      Long version) {}

  @Identity private final AssetId id;
  private final WorkspaceId workspaceId;
  private final Owner owner;
  private final UserId uploadedBy;
  private final FileName fileName;
  private ContentType contentType;
  private final FileSize size;
  private ObjectKey objectKey;
  private Status status;
  private ScanStatus scanStatus;
  private List<String> thumbnailKeys;
  private Integer width;
  private Integer height;
  private String sha256;
  private Instant deletedAt;
  private final Instant createdAt;
  private Instant updatedAt;
  private final Long version;

  private Asset(State state) {
    id = new AssetId(state.id());
    workspaceId = new WorkspaceId(state.workspaceId());
    owner = new Owner(state.ownerType(), state.ownerId());
    uploadedBy = new UserId(state.uploadedBy());
    fileName = new FileName(state.fileName());
    contentType = new ContentType(state.contentType());
    size = new FileSize(state.sizeBytes());
    objectKey = new ObjectKey(state.objectKey());
    status = state.status();
    scanStatus = state.scanStatus();
    thumbnailKeys = List.copyOf(state.thumbnailKeys());
    width = state.width();
    height = state.height();
    sha256 = state.sha256();
    deletedAt = state.deletedAt();
    createdAt = state.createdAt();
    updatedAt = state.updatedAt();
    version = state.version();
  }

  public static Validation<Seq<InvalidInput>, Asset> validateThenCreate(
      AssetId id,
      WorkspaceId workspaceId,
      Owner owner,
      UserId uploader,
      String fileName,
      String contentType,
      long sizeBytes,
      long maxSizeBytes,
      Instant now) {
    return Validation.combine(
            FileName.validateThenCreate(fileName),
            ContentType.validateThenCreate(contentType),
            FileSize.validateThenCreate(sizeBytes, maxSizeBytes))
        .ap((validName, validType, validSize) ->
            new Asset(
                new State(
                    id.value(),
                    workspaceId.value(),
                    owner.kind(),
                    owner.id(),
                    uploader.value(),
                    validName.value(),
                    validType.value(),
                    validSize.bytes(),
                    ObjectKey.upload(workspaceId, id).value(),
                    Status.PENDING_UPLOAD,
                    null,
                    List.of(),
                    null,
                    null,
                    null,
                    null,
                    now,
                    now,
                    null)));
  }

  /** Reads back what {@link #state()} returned. */
  public static Asset restore(State state) {
    return new Asset(state);
  }

  /**
   * @param storedAt the copy that the browser cannot write to
   */
  public Either<AssetError, Void> confirmUpload(long actualSize, ObjectKey storedAt, Instant now) {
    if (status != Status.PENDING_UPLOAD) {
      return illegal(Status.SCANNING);
    }
    if (actualSize != size.bytes()) {
      return Either.left(new UploadIncomplete(id));
    }
    objectKey = storedAt;
    become(Status.SCANNING, now);
    registerEvent(new AssetEvent.UploadConfirmed(state()));
    return Either.right(null);
  }

  /** Changes nothing when the asset is not being scanned: results can arrive twice, or late. */
  public Either<AssetError, Void> applyProcessingResult(ProcessingResult result, Instant now) {
    if (status != Status.SCANNING) {
      return Either.right(null);
    }
    scanStatus = result.scanStatus();
    sha256 = result.sha256();
    switch (result.scanStatus()) {
      case CLEAN -> {
        thumbnailKeys = List.copyOf(result.thumbnailKeys());
        width = result.width();
        height = result.height();
        if (result.detectedContentType() != null
            && !result.detectedContentType().equals(contentType.value())) {
          contentType = ContentType.UNKNOWN;
        }
        become(Status.READY, now);
      }
      case INFECTED -> become(Status.QUARANTINED, now);
      case FAILED -> become(Status.FAILED, now);
    }
    return Either.right(null);
  }

  /** The worker did not answer in time. */
  public Either<AssetError, Void> failScan(Instant now) {
    if (status != Status.SCANNING) {
      return illegal(Status.FAILED);
    }
    become(Status.FAILED, now);
    return Either.right(null);
  }

  /** The upload was never completed. */
  public Either<AssetError, Void> expireUpload(Instant now) {
    if (status != Status.PENDING_UPLOAD) {
      return illegal(Status.DELETED);
    }
    deletedAt = now;
    become(Status.DELETED, now);
    return Either.right(null);
  }

  public Either<AssetError, Void> delete(UserId actor, Instant now) {
    if (status != Status.READY && status != Status.FAILED && status != Status.QUARANTINED) {
      return illegal(Status.DELETED);
    }
    deletedAt = now;
    become(Status.DELETED, now);
    registerEvent(new AssetEvent.AssetRemoved(state(), actor));
    return Either.right(null);
  }

  private void become(Status next, Instant now) {
    status = next;
    updatedAt = now;
  }

  private Either<AssetError, Void> illegal(Status to) {
    return Either.left(new IllegalTransition(id, status, to));
  }

  public Either<AssetError, Void> requireDownloadable() {
    return isDownloadable() ? Either.right(null) : Either.left(new AssetNotReady(id, status));
  }

  public boolean isDownloadable() {
    return status == Status.READY;
  }

  /** The key of a thumbnail with this longest side. */
  public Either<AssetError, String> thumbnail(int size) {
    return requireDownloadable()
        .flatMap(ok ->
            thumbnailKeys.stream()
                .filter(it -> it.endsWith("/" + size + ".webp"))
                .findFirst()
                .<Either<AssetError, String>>map(Either::right)
                .orElseGet(() -> Either.left(new ThumbnailNotFound(id))));
  }

  /** Everything there may be in storage. Browsers can write to the upload key again and again. */
  public List<String> allObjectKeys() {
    var keys = new LinkedHashSet<String>();
    keys.add(ObjectKey.upload(workspaceId, id).value());
    keys.add(objectKey.value());
    keys.addAll(thumbnailKeys);
    return List.copyOf(keys);
  }

  public AssetId id() {
    return id;
  }

  public WorkspaceId workspaceId() {
    return workspaceId;
  }

  public Owner owner() {
    return owner;
  }

  public UserId uploadedBy() {
    return uploadedBy;
  }

  public Status status() {
    return status;
  }

  public ObjectKey objectKey() {
    return objectKey;
  }

  public State state() {
    return new State(
        id.value(),
        workspaceId.value(),
        owner.kind(),
        owner.id(),
        uploadedBy.value(),
        fileName.value(),
        contentType.value(),
        size.bytes(),
        objectKey.value(),
        status,
        scanStatus,
        thumbnailKeys,
        width,
        height,
        sha256,
        deletedAt,
        createdAt,
        updatedAt,
        version);
  }
}
