# Collab app – Assets module

Dec 21, 2026

## Summary

The Assets module handles uploaded files: it hands out presigned URLs so files go straight between the browser and object storage, keeps file metadata, and gates downloads on the permissions of whatever the file is attached to. It is the `assets` package of the Spring Modulith app and owns the `assets` schema. Virus scanning and thumbnails happen in the Worker. Shared rules are in **Collab app – shared contracts and conventions**. Errors follow [Use Vavr for domain validation and use case results](adr/261223-use-vavr-for-domain-validation-and-use-case-results.md).

## Responsibilities

- Issue presigned upload URLs and confirm uploads.
- Keep asset metadata and status (pending, scanning, ready, quarantined, deleted).
- Issue presigned download and thumbnail URLs after a permission check.
- Decide access from the owner: a channel, a canvas document, or a user (avatars).
- Publish `AssetUploaded` and `AssetDeleted`; apply `AssetProcessed` results from the Worker.
- Answer other modules: can these assets be attached, and what are their details.

## Non-goals

- Scanning, thumbnails and purging objects (Worker).
- Image editing or format conversion.
- Resumable or multipart uploads in v1 (100 MB fits in one PUT).

## Dependencies

| Direction | Party | How | For |
| --- | --- | --- | --- |
| Calls | Object storage | AWS SDK for Java v2 (`S3Client`, `S3Presigner`), path-style | Presign, HEAD to confirm |
| Calls | PostgreSQL `assets` schema | JPA | Metadata |
| Calls | `auth` API (`WorkspaceDirectory`) | In process | Membership, legal hold |
| Calls | `AssetAccessPolicy` beans from `messaging` and `canvas` | In process (SPI) | Can this user read or attach to this owner? |
| Publishes | Kafka `collab.assets.v1` | Modulith externalization | Uploaded, deleted |
| Consumes | Kafka `collab.jobs-results.v1` (`AssetProcessed`) | Spring Kafka, `app` role | Scan and thumbnail results |
| Called by | Web app | REST | Upload, download |
| Called by | `messaging`, `canvas` modules | `AssetsApi` | Validate attachments |

Module dependencies run one way: `messaging` and `canvas` depend on `assets`, never the reverse, so Spring Modulith sees no cycle. Assets defines the `AssetAccessPolicy` interface; `messaging` and `canvas` each provide a bean for their owner type, and Assets picks the bean matching an asset’s `ownerType`.

## Module API

```java
// assets root package
public interface AssetsApi {
    /** Attachable when every asset belongs to the workspace and owner,
     *  was uploaded by userId, and is READY. */
    AttachmentCheck checkAttachable(UUID workspaceId, UUID userId, OwnerType ownerType, UUID ownerId,
                                    Collection<UUID> assetIds);
    List<AssetSummary> find(Collection<UUID> assetIds);
}

/** Plain Java on purpose: module APIs do not expose Vavr types. */
public sealed interface AttachmentCheck {
    record Attachable() implements AttachmentCheck {}
    record NotAttachable(Set<UUID> assetIds) implements AttachmentCheck {}
}

public enum OwnerType { CHANNEL, DOCUMENT, USER }
public enum AssetStatus { PENDING_UPLOAD, SCANNING, READY, QUARANTINED, FAILED, DELETED }

public record AssetSummary(UUID id, UUID workspaceId, OwnerType ownerType, UUID ownerId,
        String fileName, String contentType, long sizeBytes, AssetStatus status,
        boolean hasThumbnail, Integer width, Integer height) {}

/** Where files are in object storage, for the worker. Only files that are READY. */
public interface StoredFiles {
    List<StoredFile> findOwnedBy(OwnerType ownerType, UUID ownerId, Collection<UUID> assetIds);
    List<StoredFile> findReadableBy(UUID userId, Collection<UUID> assetIds);
}
public record StoredFile(UUID id, String objectKey, String contentType, long sizeBytes,
        String thumbnailKey) {}   // of 1024 px, or null

/** Implemented by messaging (CHANNEL) and canvas (DOCUMENT). */
public interface AssetAccessPolicy {
    OwnerType ownerType();
    boolean canRead(UUID userId, UUID ownerId);
    boolean canUpload(UUID userId, UUID ownerId);
}

// Application events, @Externalized to collab.assets.v1 keyed by assetId
public record AssetUploaded(UUID eventId, Instant occurredAt, UUID workspaceId, UUID assetId, OwnerType ownerType, UUID ownerId,
        String objectKey, String fileName, String contentType, long sizeBytes, UUID uploadedBy) {}
public record AssetDeleted(UUID eventId, Instant occurredAt, UUID workspaceId, UUID assetId, String objectKey, UUID actorId) {}
```

`USER` assets (avatars) need no policy bean: any member of a workspace the owner belongs to can read them, and only the owner can upload.

## Domain model and ports

### Aggregate

`Asset` is the only aggregate. Its status changes only through these methods, which enforce the state table in the Data model section:

```java
@AggregateRoot
public class Asset {
    public static Validation<Seq<InvalidInput>, Asset> validateThenCreate(
            AssetId id, WorkspaceId ws, Owner owner, UserId uploader,
            String fileName, String contentType, long sizeBytes, long maxSizeBytes, Instant now);
    public Either<AssetError, Void> confirmUpload(long actualSize, ObjectKey storedAt, Instant now);      // PENDING_UPLOAD -> SCANNING
    public Either<AssetError, Void> applyProcessingResult(ProcessingResult result, Instant now); // SCANNING -> READY | QUARANTINED | FAILED
    public Either<AssetError, Void> failScan(Instant now);                                // SCANNING -> FAILED (timeout)
    public Either<AssetError, Void> expireUpload(Instant now);                            // PENDING_UPLOAD -> DELETED
    public Either<AssetError, Void> delete(UserId actor, Instant now);                    // READY | FAILED | QUARANTINED -> DELETED
    public boolean isDownloadable();                                  // READY only
    public ObjectKey objectKey();
}
```

`validateThenCreate` builds `FileName`, `ContentType` and `FileSize` through their own `validateThenCreate` and combines them, so one call reports every invalid field. An illegal transition returns `Left(IllegalTransition)` and leaves the asset unchanged. `applyProcessingResult` on an asset that is no longer `SCANNING` returns `Right` and changes nothing (idempotent replays).

Value objects: `Owner` (`OwnerType` + id), `FileName` (sanitised), `ContentType`, `FileSize` (1 byte to the configured maximum), `ObjectKey`, `ProcessingResult`, `Dimensions`, `Sha256`.

Domain events: `UploadConfirmed`, `AssetRemoved`. The domain has its own `Status`, `OwnerKind` and `ScanStatus`, equal to the enums in the module API.

### Errors

Expected failures are one sealed hierarchy in `domain.error`. No error carries a file name, because errors may be logged.

```java
public sealed interface AssetError {
    sealed interface InvalidInput extends AssetError {
        record InvalidFileName() implements InvalidInput {}      // empty after sanitising
        record InvalidContentType() implements InvalidInput {}
        record InvalidFileSize(long sizeBytes, long maxSizeBytes) implements InvalidInput {}
    }
    record InvalidUpload(List<InvalidInput> errors) implements AssetError {} // the failed Validation, as one Left
    record QuotaExceeded(long quotaBytes) implements AssetError {}
    record UploadIncomplete(AssetId id) implements AssetError {}
    record AssetNotFound(AssetId id) implements AssetError {}    // also when the caller may not see it
    record NotPermitted() implements AssetError {}
    record AssetNotReady(AssetId id, Status status) implements AssetError {}
    record ThumbnailNotFound(AssetId id) implements AssetError {}
    record IllegalTransition(AssetId id, Status from, Status to) implements AssetError {}
}
```

### Domain services

- `FileNameSanitizer` – strips path separators and control characters, limits to 255 characters.
- `QuotaPolicy` – given current workspace usage and the new size, returns `Either<AssetError, Void>`: `Left(QuotaExceeded)` when the upload does not fit.
- `ContentDispositionFormatter` – RFC 6266 header with an RFC 5987 encoded file name.

### Application services (inbound ports)

| Port | Use cases | Service |
| --- | --- | --- |
| `RequestUploadUseCase` | `RequestUpload`: announces a file and returns where to put it | `RequestUploadHandler` |
| `ConfirmUploadUseCase` | `ConfirmUpload`: the file is there, so the scan can start | `ConfirmUploadHandler` |
| `DeleteAssetUseCase` | `DeleteAsset` | `DeleteAssetHandler` |
| `RecordProcessingResultUseCase` | `RecordProcessingResult`, from `AssetProcessed` | `RecordProcessingResultHandler` |
| `CleanUpScans` | `failStuckScans`, for the scheduled job | `CleanUpScansHandler` |
| `ReadAssets` | `get`, `getMany`, `downloadUrl`, `thumbnailUrl` | `ReadAssetsHandler` |
| `CheckAttachments` | Backs `AssetsApi.checkAttachable` and `find` | `CheckAttachmentsHandler` |
| `LocateFiles` | Backs `StoredFiles` | `LocateFilesHandler` |
| `RetainAssets` | Backs `AssetRetention` (purge, expire stale uploads) | `RetainAssetsHandler` |

What changes something takes a command, as in the shared contracts. The commands only check that the file name, content type, scan status and thumbnail keys are there; the size, the allowed characters and the quota are rules of the domain. So a request with a blank name gets a 400 before anyone looks at its size.

Results follow the shared contracts. Use cases fail with `AssetFailure` from `port/in`, which the application layer maps from `AssetError`. Commands return `Either<AssetFailure, Void>`, except `RequestUpload`, which returns `Either<AssetFailure, UploadTicket>` (asset id, URL, headers, expiry), and `ConfirmUpload`, which returns `Either<AssetFailure, AssetView>`, and `get`, `downloadUrl` and `thumbnailUrl` return `Either<AssetFailure, T>` with what they read. `getMany` returns a plain list, because unreadable ids are omitted. Use cases that write carry `@UseCaseTransaction`, so a `Left` rolls back. The others that change an asset do it through `AssetTransitions`, which has the transaction: slow storage may not hold on to a database connection.

`failStuckScans` and expiring stale uploads handle each asset in its own transaction, so one `Left` does not undo the rest of the batch.

### Outbound ports and adapters

| Port | Kind | Adapter |
| --- | --- | --- |
| `AssetRecords` | Stores and finds assets as `AssetRecord`. Behind the domain repository `AssetRepository`, which `StoredAssetRepository` in the application layer implements | `adapter.out.persistence` (JPA + MapStruct) |
| `AssetQueries` | Query port (usage per workspace, stuck scans) | `adapter.out.persistence` |
| `AssetMetrics` | Counts and durations | `adapter.out.metrics` (Micrometer) |
| `ObjectStore` | `presignUpload`, `presignDownload`, `presignThumbnail`, `size`, `copy`, `delete` | `adapter.out.s3` (AWS SDK v2) |
| `OwnerAccess` | `canRead` / `canUpload` for an owner type and id | `adapter.out.modules` – picks the `AssetAccessPolicy` bean for the owner type; handles `USER` itself via `auth` |
| `WorkspaceMembership` | Membership and admin role | `adapter.out.modules` → `auth.WorkspaceDirectory` |
| `IntegrationEventPublisher` | Publish `AssetUploaded`, `AssetDeleted` | `adapter.out.events` |

Inbound adapters: `adapter.in.web` (REST), `adapter.in.kafka` (`AssetProcessed` listener, `app` role), `adapter.in.api` (`AssetsApi`, `AssetRetention`), `adapter.in.scheduling` (stuck-scan job).

## REST API

Schemas in `contracts/openapi/assets.yaml`.

| Method and path | Access | Behaviour |
| --- | --- | --- |
| `POST /api/v1/assets/uploads` | `canUpload` on the owner | Body `{ workspaceId, ownerType, ownerId, fileName, contentType, sizeBytes }`. Creates a `PENDING_UPLOAD` asset and returns `{ assetId, uploadUrl, headers, expiresAt }`. The URL is a presigned PUT valid for 15 min, signed for the exact `Content-Type` and `Content-Length`. |
| `POST /api/v1/assets/{id}/complete` | Uploader | Copies the upload to its final key and checks that it has the declared size (S3 HEAD), sets `SCANNING`, publishes `AssetUploaded`. Returns the asset. Idempotent. |
| `GET /api/v1/assets/{id}` | `canRead` | Metadata and status. The client polls this every second (up to 60 s) after `complete` until `READY`. |
| `GET /api/v1/assets?ids=` | `canRead` for each | Batch metadata, max 100; unreadable ids are omitted. |
| `GET /api/v1/assets/{id}/download` | `canRead`, status `READY` | 302 to a presigned GET valid for 5 min with `Content-Disposition: attachment; filename*=UTF-8''<name>`. |
| `GET /api/v1/assets/{id}/thumbnail?size=256\|1024` | `canRead`, thumbnail exists | 302 to a presigned GET valid for 1 hour (cacheable by the browser). |
| `DELETE /api/v1/assets/{id}` | Uploader, workspace admin | Soft delete, publishes `AssetDeleted`. Messages and documents show “file removed”. |

The `ownerId` for a file attached to a message that is not yet sent is the channel id; for canvas images it is the document id. A message or document that references an asset calls `AssetsApi.checkAttachable` before saving, and turns `NotAttachable` into an error of its own module.

## Data model

Schema `assets`. Migrations in `db/migration/assets/`.

```sql
create table assets (
  id               uuid primary key,
  workspace_id     uuid not null,
  owner_type       text not null check (owner_type in ('CHANNEL','DOCUMENT','USER')),
  owner_id         uuid not null,
  uploaded_by      uuid not null,
  file_name        text not null check (length(file_name) between 1 and 255),
  content_type     text not null,
  size_bytes       bigint not null check (size_bytes between 1 and 104857600),
  object_key       text not null unique,          -- {workspaceId}/{assetId}/upload until complete, then .../{random id}
  status           text not null,
  scan_status      text,                          -- CLEAN, INFECTED, FAILED
  thumbnail_keys   text[] not null default '{}',
  width            int,
  height           int,
  sha256           text,                          -- set by the Worker
  deleted_at       timestamptz,
  created_at       timestamptz not null default now(),
  updated_at       timestamptz not null,
  version          bigint not null default 0
);
create index on assets (workspace_id, owner_type, owner_id);
create index on assets (status, created_at) where status in ('PENDING_UPLOAD','SCANNING');
create index on assets (deleted_at) where deleted_at is not null;
```

File names are stored as given (after stripping path separators and control characters) and used only in `Content-Disposition`; object keys never contain them.

### Asset states

| From | To | Trigger |
| --- | --- | --- |
| – | `PENDING_UPLOAD` | `POST /uploads` |
| `PENDING_UPLOAD` | `SCANNING` | `POST /{id}/complete` with a matching object |
| `PENDING_UPLOAD` | `DELETED` | Not completed within 24 h (Worker clean-up) |
| `SCANNING` | `READY` | `AssetProcessed` with `scanStatus = CLEAN` |
| `SCANNING` | `QUARANTINED` | `AssetProcessed` with `INFECTED`; the Worker deletes the object |
| `SCANNING` | `FAILED` | `AssetProcessed` with `FAILED`, or no result within 15 min |
| `READY` | `DELETED` | `DELETE /{id}`; the object is purged after 30 days unless under legal hold |

Only `READY` assets can be downloaded or attached.

## Events

| Event | Direction | Notes |
| --- | --- | --- |
| `AssetUploaded` | Published on `complete` | The Worker scans, extracts dimensions and hash, makes thumbnails for images (PNG, JPEG, GIF, WebP) and PDFs (first page) |
| `AssetDeleted` | Published on delete | The Worker purges objects after the retention period |
| `AssetProcessed` | Consumed from `collab.jobs-results.v1` | Sets `scan_status`, `status`, `thumbnail_keys`, `width`, `height`, `sha256`. Idempotent: ignored if the asset is no longer `SCANNING` |

## Security

- Buckets are private. Every read and write goes through a presigned URL issued after a permission check; the browser never holds storage credentials.
- An upload URL still works after `complete`, so the browser could replace a file that was already scanned. Therefore `complete` first copies the file to a key that no browser ever had a URL for. Only that copy is scanned and served.
- Upload URLs are signed for one key, one `Content-Type` and one `Content-Length`, and expire after 15 minutes.
- Downloads always use `Content-Disposition: attachment`, so uploaded HTML or SVG never renders on our origin. Thumbnails are WebP made by the Worker, served inline.
- Content types are taken from the client but checked by the Worker (magic bytes); a mismatch sets the stored `content_type` to `application/octet-stream`. The Worker leaves `detectedContentType` empty when the magic bytes are not conclusive (plain text, or a zip that may be an Office file).
- Bucket CORS allows `PUT` and `GET` only from the web app origin, with `Content-Type` as the only allowed request header.
- Limits: 100 MB per file; 20 uploads per minute per user; per-workspace quota of 50 GB (Proposed – confirm).

## Key flows

### Upload

1. The client calls `POST /api/v1/assets/uploads` with the file details.
2. Assets checks `canUpload` on the owner, the size limit and the rate limit, inserts a `PENDING_UPLOAD` row, and returns a presigned PUT URL.
3. The client PUTs the file straight to object storage, showing progress.
4. The client calls `POST /api/v1/assets/{id}/complete`. Assets copies the object to its final key, checks the size, sets `SCANNING`, and publishes `AssetUploaded` in the same transaction. The storage calls come before the transaction, so slow storage does not hold database connections.
5. The Worker scans the file and makes thumbnails, then publishes `AssetProcessed`.
6. Assets applies the result. The client, polling `GET /assets/{id}`, sees `READY` and enables sending the message or placing the image.

### Download

1. The client renders attachments from message or document data (asset ids) plus a batch `GET /api/v1/assets?ids=`.
2. For a thumbnail or download, the browser requests `/thumbnail` or `/download` with the access token. Because `<img>` tags cannot send headers, the web app fetches the redirect target with `fetch()` and uses the presigned URL it receives (`GET ...?redirect=false` returns `{ url, expiresAt }` as JSON instead of a 302).

### Stuck scans

A scheduled job in Assets (every 5 minutes, ShedLock) marks assets `FAILED` that have been `SCANNING` for over 15 minutes, and logs a warning. Users can delete and upload again.

### Delete

1. `DELETE /api/v1/assets/{id}` sets `deleted_at` and `status = DELETED`, and publishes `AssetDeleted`.
2. The Worker deletes the objects after 30 days, unless the workspace is under legal hold. `AssetRetention.purgeDeletedBefore` works in batches of 1,000 rows and has the Worker delete the objects of a batch before the rows go. Keys ending in `.webp` are in the thumbnails bucket.

## Configuration

| Variable | Default | Meaning |
| --- | --- | --- |
| `ASSETS_BUCKET_UPLOADS` | `collab-uploads` | Bucket for originals |
| `ASSETS_BUCKET_THUMBNAILS` | `collab-thumbnails` | Bucket for thumbnails |
| `ASSETS_MAX_SIZE_BYTES` | `104857600` | 100 MB |
| `ASSETS_UPLOAD_URL_TTL` | `PT15M` | Presigned PUT lifetime |
| `ASSETS_DOWNLOAD_URL_TTL` | `PT5M` | Presigned GET lifetime for originals |
| `ASSETS_THUMBNAIL_URL_TTL` | `PT1H` | Presigned GET lifetime for thumbnails |
| `ASSETS_SCAN_TIMEOUT` | `PT15M` | After this, `SCANNING` becomes `FAILED` |
| `ASSETS_UPLOADS_PER_MINUTE` | `20` | Uploads a user may start per minute |
| `ASSETS_WORKSPACE_QUOTA_BYTES` | `53687091200` | 50 GB |

Presigned URLs must use the public storage hostname (`S3_PUBLIC_ENDPOINT`), which can differ from the in-cluster `S3_ENDPOINT`.

## Errors and resilience

Expected failures reach `adapter.in.web` as a `Left` and map to one problem-details `code` each, in an exhaustive `switch`:

| Error | Response |
| --- | --- |
| `InvalidUpload` | 400 `INVALID_UPLOAD`, listing every invalid field |
| `NotPermitted` | 403 `NOT_PERMITTED` |
| `AssetNotFound` | 404 `ASSET_NOT_FOUND` |
| `ThumbnailNotFound` | 404 `THUMBNAIL_NOT_FOUND` |
| `UploadIncomplete` | 409 `UPLOAD_INCOMPLETE` |
| `AssetNotReady` | 409 `ASSET_NOT_READY` |
| `IllegalTransition` | 409 `ILLEGAL_ASSET_TRANSITION` |
| `QuotaExceeded` | 413 `QUOTA_EXCEEDED` |

An `InvalidInput` only reaches the web adapter inside `InvalidUpload`; on its own it maps to the same 400. The `AssetProcessed` listener logs a `Left` and acknowledges the message, because a retry would give the same answer. Only exceptions are retried. A result that misses something goes to the dead-letter topic at once.

| Situation | Behaviour |
| --- | --- |
| Object missing or wrong size on `complete` | 409 `UPLOAD_INCOMPLETE`; the client may retry the PUT while the URL is valid, or start again. |
| Storage unreachable | Presign still works (it is local signing). An infrastructure failure, so `ObjectStore` throws; `complete` returns 503 and the client retries. |
| Duplicate `AssetProcessed` | Ignored unless the asset is `SCANNING`. |
| Redis unreachable | The upload rate limit is not enforced. |
| Quota exceeded | 413 `QUOTA_EXCEEDED` on `POST /uploads`. |

## Observability

- Metrics: `assets_uploads_total{result}`, `assets_upload_bytes_total`, `assets_scan_duration_seconds` (from `complete` to result), `assets_status{status}` gauge, `assets_quarantined_total`.
- Logs: `assetId`, `workspaceId`, `ownerType`; never file names.

## Testing

- **Unit:** state transitions (including `Left(IllegalTransition)` for each illegal one), several invalid fields reported together by `validateThenCreate`, file name sanitising, `Content-Disposition` encoding, quota maths.
- **Module:** `@ApplicationModuleTest` with PostgreSQL and a Garage or SeaweedFS Testcontainer; real presigned PUT and GET round trip; `AssetUploaded` published only after a valid `complete`; a `Left` returned after a write leaves no row and no event.
- **Access:** a user without read access to a channel gets 404 for its assets; quarantined and pending assets cannot be downloaded or attached.

## Build and deploy

- Code: `app/src/main/java/com/<company>/collab/assets/`, `in the hexagonal layout from the shared contracts doc`.
- Runs in the `app` role; the `AssetProcessed` consumer runs there too (consumer group `collab-app-jobs-results-assets`).

## Open questions

- [ ] Is a 50 GB per-workspace quota right, and who can raise it?
- [ ] Do we need to block any file types outright (for example executables), or is scanning enough?
- [ ] Should avatars be cropped and resized server-side, or is the 256 px thumbnail enough?
