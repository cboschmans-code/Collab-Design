# Collab app – Canvas module

Dec 21, 2026

## Summary

The Canvas module owns canvas documents: metadata, sharing, stored Yjs state, the JSON projection, versions, comments and export requests. It is the `canvas` package of the Spring Modulith app and owns the `canvas` schema. It never decodes Yjs: the canvas sync service builds snapshots and projections and hands them over through an internal API, as RFC-0001 proposes. Shared rules are in **Collab app – shared contracts and conventions**; the sync side is in **Collab app – Canvas sync service**. Errors follow [Use Vavr for domain validation and use case results](adr/261223-use-vavr-for-domain-validation-and-use-case-results.md).

## Responsibilities

- Document lifecycle: create, rename, duplicate, delete, transfer ownership.
- Sharing and access decisions (`EDIT`, `VIEW`, `NONE`) for every caller: the web app, canvas sync, Assets and the Worker.
- Storing snapshots (Yjs state as `bytea`, projection as `jsonb`) and keeping version history.
- Single-user mode when the `canvas-collaboration` flag is off for a workspace: the web app loads and saves state over REST.
- Comments on canvases (stored here, not in the Yjs document, so viewers can comment).
- Export requests and status; thumbnails are made by the Worker.
- Telling canvas sync about permission and flag changes (Redis), and the rest of the system about content changes (Kafka).

## Non-goals

- Real-time relay, merging and projection building (canvas sync).
- Validating what a client writes into a document (RFC-0001: the server checks who writes, not what). Canvas validates the projection’s JSON schema and reports failures.
- Per-layer permissions or locking.

## Dependencies

| Direction | Party | How | For |
| --- | --- | --- | --- |
| Calls | PostgreSQL `canvas` schema | JPA, `JdbcClient` | Documents, grants, snapshots, comments, exports |
| Calls | `auth` (`WorkspaceDirectory`) | Port + module adapter | Roles, members, legal hold |
| Calls | `messaging` (`ChannelAccess`, `ChannelDirectory`) | Port + module adapter | Channel-wide shares |
| Calls | `assets` (`AssetsApi`) | Port + module adapter | Image elements’ asset ids |
| Calls | Redis | Lettuce | `canvas:permissions-changed`, `canvas:collab-flag-changed`, permission cache |
| Calls | Object storage | AWS SDK v2 | Presigned URLs for thumbnails and exports |
| Publishes | Kafka `collab.canvas.v1` | Modulith externalization | `CanvasUpdated`, `DocumentDeleted`, `DocumentShared`, `CommentCreated`, `ExportRequested` |
| Consumes | Kafka `collab.jobs-results.v1` | Spring Kafka, `app` role, group `collab-app-jobs-results-canvas` | `ThumbnailCreated`, `ExportCompleted` |
| Called by | Web app | REST | Everything except live editing |
| Called by | Canvas sync | `/internal/*` REST with a service token | Access checks, load state, store snapshots |
| Called by | `assets`, `worker` modules | Module API | Access, snapshots, retention |

## Module API

```java
public enum DocumentAccessLevel { EDIT, VIEW, NONE }

public interface DocumentAccess {
    DocumentAccessLevel accessOf(UUID userId, UUID documentId);
    Set<UUID> readableDocumentIds(UUID userId, UUID workspaceId);    // cached 60 s
}

public interface CanvasSnapshots {                                    // for the Worker
    Optional<SnapshotData> latest(UUID documentId);
    Optional<SnapshotData> version(UUID documentId, long snapshotVersion);
}
public record SnapshotData(UUID documentId, long snapshotVersion, byte[] yjsState,
                           String projectionJson, int schemaVersion) {}

// deleteObjects removes objects from storage; call it before the rows go. Both return how many documents were purged.
public interface CanvasRetention {
    Map<UUID, Integer> purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces, Consumer<List<String>> deleteObjects);
    int purgeWorkspace(UUID workspaceId, Consumer<List<String>> deleteObjects);
}

// Integration events, @Externalized to collab.canvas.v1 keyed by documentId
// Each also starts with eventId and occurredAt, as every integration event does.
public record CanvasUpdated(UUID workspaceId, UUID documentId, String title, long snapshotVersion,
                            String plainText, List<UUID> editorIds) {}
public record DocumentDeleted(UUID workspaceId, UUID documentId, UUID actorId) {}
public record DocumentShared(UUID workspaceId, UUID documentId, String title, UUID sharedBy,
                             List<UUID> newUserIds, Role role) {}   // EDITOR or VIEWER
public record CommentCreated(UUID workspaceId, UUID documentId, String title, UUID threadId, UUID commentId,
                             UUID authorId, String text, List<UUID> mentionedUserIds, List<UUID> notifyUserIds) {}
public record ExportRequested(UUID workspaceId, UUID exportId, UUID documentId,
                              long snapshotVersion, Format format, String pageId, double scale,
                              UUID requestedBy) {}   // PNG or PDF; pageId null for the first page
```

Canvas also provides the `DOCUMENT` `AssetAccessPolicy` bean: `canRead` = `VIEW` or better, `canUpload` = `EDIT`.

## Domain model and ports

### Aggregates

| Aggregate | Identity | Holds | Invariants |
| --- | --- | --- | --- |
| `CanvasDocument` | `DocumentId` | Workspace, `DocumentTitle`, owner, grants, current snapshot version, stored size, projection status, deleted | Exactly one owner; the owner’s access cannot be lowered except by `transferOwnership`; at most 200 grants; a deleted document accepts no changes; snapshot versions only increase |
| `Snapshot` | (`DocumentId`, version) | Yjs state, projection, schema version, sizes, kind (`AUTO` / `NAMED`), name, created by, Yjs version | Immutable once stored; named snapshots need a name (1–80 chars) |
| `CommentThread` | `CommentId` | Document, page id, anchor (a point, optionally relative to a node), who started it, comments, resolved | Only the author edits a comment; any editor or the thread author resolves; a resolved thread accepts no replies until reopened |
| `CanvasExport` | `ExportId` | Document, snapshot version, format, status, object key, error | `REQUESTED` → `COMPLETED` or `FAILED`, once |
| `WorkspaceCanvasSettings` | `WorkspaceId` | `collaborationEnabled` | – |

Grants are value objects inside `CanvasDocument`: `Grant(subject, role)` where the subject is a user, a channel, or the whole workspace, and the role is `EDITOR` or `VIEWER`.

The aggregates and value objects are created through `validateThenCreate`. Methods that an invariant can refuse, such as `transferOwnership`, return `Either<CanvasError, Void>`.

Domain events: `DocumentCreated`, `DocumentRenamed`, `GrantsChanged` (with users who gained and lost access), `OwnershipTransferred`, `SnapshotStored`, `DocumentRemoved`, `ExportRequestedEvent`, `CollaborationToggled`.

### Errors

Expected failures are one sealed hierarchy in `domain.error`. No error carries canvas content or titles, because errors may be logged.

```java
public sealed interface CanvasError {
    sealed interface InvalidInput extends CanvasError {
        record InvalidTitle() implements InvalidInput {}
        record InvalidVersionName() implements InvalidInput {}
        record InvalidComment() implements InvalidInput {}
    }
    record InvalidRequest(List<InvalidInput> errors) implements CanvasError {} // the failed Validation, as one Left
    record NotPermitted() implements CanvasError {}

    sealed interface DocumentError extends CanvasError {
        record DocumentNotFound(DocumentId id) implements DocumentError {} // also when deleted or not visible
        record ThumbnailNotFound(DocumentId id) implements DocumentError {}
        record OwnerAccessFixed(DocumentId id) implements DocumentError {} // only transferOwnership may lower it
        record TooManyGrants(int max) implements DocumentError {}
    }
    sealed interface SnapshotError extends CanvasError {
        record VersionNotFound(long version) implements SnapshotError {}
        record StaleBaseVersion(long currentVersion) implements SnapshotError {}
        record StateTooLarge(long bytes, long hardLimit) implements SnapshotError {}
        record CollaborationOn(WorkspaceId id) implements SnapshotError {}
    }
    record CommentNotFound(CommentId id) implements CanvasError {}
    record ThreadResolved(CommentId id) implements CanvasError {}
    record ExportNotFound(ExportId id) implements CanvasError {}
}
```

### Domain services

- `AccessResolver` – combines owner, user grants, channel grants (via membership answers from a port, passed in), workspace grant and workspace role into `EDIT` / `VIEW` / `NONE`. Workspace owners get `VIEW` on everything (compliance); guests get access only through user grants.
- `SnapshotRetentionPolicy` – which auto snapshots to keep (see the retention table).
- `ProjectionInspector` – validates projection JSON against the schema for its `schemaVersion` and extracts `plainText` (page names, layer names, text runs) up to 100 KB.

### Application services (inbound ports)

| Port | Use cases | Service |
| --- | --- | --- |
| `CreateDocumentUseCase`, `RenameDocumentUseCase`, `DuplicateDocumentUseCase`, `DeleteDocumentUseCase`, `TransferOwnershipUseCase` | Documents | One per port |
| `ReplaceGrantsUseCase`, `ForgetMemberUseCase` | Sharing; `ForgetMember` is the reaction to `auth.MemberRemoved` | One per port |
| `StoreSnapshotUseCase`, `SaveStateUseCase`, `NameVersionUseCase` | A snapshot from sync; one from an editor when collaboration is off; naming the latest version | One per port |
| `StartThreadUseCase`, `ReplyToThreadUseCase`, `EditCommentUseCase`, `DeleteCommentUseCase`, `ResolveThreadUseCase` | Comments. Resolving is also how to open a thread again | One per port |
| `RequestExportUseCase`, `CompleteExportUseCase`, `FailExportUseCase`, `RecordThumbnailUseCase` | Asking for an export, and what the worker answers | One per port |
| `SetCollaborationUseCase` | Turns collaboration on or off for a workspace | `SetCollaborationHandler` |
| `ResolveAccess` | `accessOf`, `readableDocumentIds`; backs `DocumentAccess` and `/internal/.../access` | `ResolveAccessHandler` |
| `AdmitToSync` | What sync needs to know when someone connects | `AdmitToSyncHandler` |
| `QueryDocuments` | Lists and search by title for the document browser | `QueryDocumentsHandler` |
| `QueryStates`, `QueryVersions`, `QueryGrants`, `QueryComments`, `QueryExports`, `QueryThumbnails`, `QueryCanvasSettings` | The other questions | One per port |
| `ReadSnapshots` | Backs `CanvasSnapshots`, for the worker | `ReadSnapshotsHandler` |
| `CleanUpExports` | Fails exports without an answer, and deletes old ones | `CleanUpExportsHandler` |
| `RetainCanvas` | Snapshot pruning, purge of deleted documents | `RetainCanvasHandler` |

Each `...UseCase` changes stored data. It has one method, `handle`, which takes the command of the same name: `RenameDocumentHandler` handles `RenameDocument`. What several handlers need is in `NewDocuments`, `CommentChanges`, `SnapshotWriter` and `ExportOutcomes`. The command checks that everything is there, and that nobody is in the grants twice; the domain checks the rest: titles, version names, comments, pages, anchors, the number of grants and the size of a state.

Results follow the shared contracts: commands return `Either<CanvasFailure, Void>`, and use cases that return data return `Either<CanvasFailure, T>`. `CanvasFailure` is in `port/in`; the application layer maps `CanvasError` to it. `ResolveAccess` returns plain values, because `NONE` already is an answer.

- `StoreSnapshotHandler` returns `Right(StoredSnapshot(version, overSoftLimit))` for a state over the soft limit or with an invalid projection, because the snapshot must be kept. `adapter.in.internal` answers 413 when `overSoftLimit` is true. Only a stale base or a state over the hard limit is a `Left`, and those store nothing.
- A repeated `streamId` returns `Right` and changes nothing. The use cases for the worker’s answers and for a member who left cannot be refused, so they return nothing; an answer for an export that is already finished or gone changes nothing. A message of the worker without an object key goes to the dead-letter topic.

### Outbound ports and adapters

| Port | Adapter |
| --- | --- |
| `DocumentRecords`, `SnapshotRecords`, `CommentThreadRecords`, `ExportRecords`: plain records, behind the domain repositories that the application layer implements (`StoredDocumentRepository` and so on) | `adapter.out.persistence` (JPA + MapStruct for documents, `JdbcClient` for the others; snapshot bytes are streamed when read, so that lists never load them) |
| `CanvasSettings` | `adapter.out.persistence` |
| `DocumentQueries` | `adapter.out.persistence` |
| `WorkspaceMembership` | `adapter.out.modules` → `auth.WorkspaceDirectory` |
| `ChannelMembership` | `adapter.out.modules` → `messaging.ChannelAccess` |
| `AttachmentLookup` | `adapter.out.modules` → `assets.AssetsApi` |
| `SyncNotifier` (permission and flag changes) | `adapter.out.redis` |
| `AccessCache` | `adapter.out.redis` |
| `ObjectStore` (presign thumbnails and exports) | `adapter.out.s3` |
| `IntegrationEventPublisher` | `adapter.out.events` |

Inbound adapters: `adapter.in.web` (public REST), `adapter.in.internal` (REST for canvas sync, service token only), `adapter.in.kafka` (`ThumbnailCreated`, `ExportCompleted`), `adapter.in.events` (`auth.MemberRemoved`), `adapter.in.api` (`DocumentAccess`, `CanvasSnapshots`, `CanvasRetention`, the asset policy).

## REST API

Schemas in `contracts/openapi/canvas.yaml`. “Viewer” and “editor” mean `VIEW`+ and `EDIT` from `ResolveAccess`.

| Method and path | Access | Behaviour |
| --- | --- | --- |
| `GET /api/v1/workspaces/{wsId}/documents?query=&ownedByMe=&cursor=` | Member | Readable documents, newest first, with title, owner, updated time, thumbnail availability. |
| `POST /api/v1/workspaces/{wsId}/documents` | Member, admin, owner (not guest) | Body `{ title }`. Creates the document with an empty state (snapshot version 0) and the caller as owner. |
| `GET /api/v1/documents/{id}` | Viewer | Metadata, `myAccess`, `collaborationEnabled`, `syncUrl`, current snapshot version, size. |
| `PATCH /api/v1/documents/{id}` | Editor | Rename. |
| `DELETE /api/v1/documents/{id}` | Owner, workspace admin | Soft delete; publishes `DocumentDeleted`; sync closes connections. |
| `POST /api/v1/documents/{id}/duplicate` | Viewer (not guest) | Copies the latest snapshot into a new document owned by the caller. Only the caller can open the copy. |
| `POST /api/v1/documents/{id}/transfer-ownership` | Owner; a workspace admin when the owner has left | Body `{ userId }`, a member who is not a guest; the old owner becomes editor. |
| `GET /api/v1/documents/{id}/grants` | Viewer | Current grants with names. |
| `PUT /api/v1/documents/{id}/grants` | Editor (not guest), workspace admin | Replace all grants. New ones can only go to members, and to channels that the caller can read. Publishes `DocumentShared` for new users and `canvas:permissions-changed` for users who lost or changed access. |
| `GET /api/v1/documents/{id}/state` | Viewer | Latest Yjs state (`application/octet-stream`) with header `X-Snapshot-Version`. Used in single-user mode and for read-only previews. |
| `PUT /api/v1/documents/{id}/state` | Editor, flag off only | Multipart: `state` (Yjs update), `projection` (JSON), `baseVersion`. 409 if `baseVersion` is not current. 423 `COLLABORATION_ON` if the flag is on. |
| `GET /api/v1/documents/{id}/versions?cursor=` | Viewer | Snapshots kept by retention, newest first, with kind and name. |
| `POST /api/v1/documents/{id}/versions` | Editor | Body `{ name }`. Marks the latest stored snapshot as a named version. |
| `GET /api/v1/documents/{id}/versions/{version}/state` | Viewer | That version’s Yjs state, for preview or restore (restore runs in the client, see the frontend doc). |
| `GET /api/v1/documents/{id}/thumbnail?redirect=` | Viewer | Presigned URL of the latest thumbnail (or 404). |
| `GET /api/v1/documents/{id}/comments?resolved=&cursor=` | Viewer | Comment threads with replies, oldest first, a page at a time. Without `resolved`: all of them. Deleted comments, and threads with nothing else, are left out. |
| `POST /api/v1/documents/{id}/comments` | Viewer | Body `{ pageId, anchor: { nodeId? , x, y }, body }`. |
| `POST /api/v1/comments/{threadId}/replies` | Viewer | Body `{ body }`. |
| `PATCH /api/v1/comments/{threadId}` | Thread author, editor | `{ resolved }`. |
| `PATCH` / `DELETE /api/v1/comments/{threadId}/replies/{commentId}` | Comment author | Edit or delete a comment, also the first one of a thread. |
| `POST /api/v1/documents/{id}/exports` | Viewer | Body `{ format: "png" \| "pdf", pageId?, scale? }`, with a scale of 0.5 to 4. Exports the latest snapshot; returns 202 `{ exportId }`. 404 `VERSION_NOT_FOUND` for a document without content. |
| `GET /api/v1/exports/{exportId}` | Requester, while they can open the document | Status; when completed, a presigned download URL (5 min). Gone after 7 days. |
| `GET` / `PUT /api/v1/workspaces/{wsId}/canvas-settings` | Member (get), owner or admin (put) | `{ collaborationEnabled }` – the `canvas-collaboration` flag from RFC-0001. |

Comment events reach open clients through canvas sync’s stateless messages (see the sync doc), so comment threads update live without a second socket.

## Internal API for canvas sync

Only the canvas sync service calls these, with its service token (`sub = svc:canvas-sync`). They are blocked at the ingress. Spec in `contracts/openapi/canvas-internal.yaml`.

| Method and path | Request | Response |
| --- | --- | --- |
| `POST /internal/canvas/documents/{id}/access` | `{ userId }` | `{ access: "EDIT" \| "VIEW" \| "NONE", workspaceId, collaborationEnabled, deleted }`. Never cached by Canvas for this call (RFC-0001: checked on every connection). |
| `GET /internal/canvas/documents/{id}/state` | – | `application/octet-stream` Yjs state; headers `X-Snapshot-Version`, `X-Workspace-Id`. Empty body with version `0` for a new document. |
| `POST /internal/canvas/documents/{id}/snapshots` | Multipart: `state` (octet-stream), `projection` (JSON), `meta` (JSON: `baseVersion`, `editorIds[]`, `yjsVersion`, `streamId`) | `201 { snapshotVersion }`. `409 { currentVersion }` if `baseVersion` is stale. `413 STATE_OVER_SOFT_LIMIT { snapshotVersion }` when it is stored but getting too large, `413 STATE_TOO_LARGE` when it is not stored (see Limits). |
| `POST /internal/canvas/documents/access-batch` | `{ documentId, userIds[] }`, at most 500 | `{ userId: access }`, used when re-checking after a permission change. |

Snapshot storing is idempotent on `(documentId, streamId)`: a retry after a timeout returns the version already stored.

## Data model

Schema `canvas`. Migrations in `db/migration/canvas/`. Snapshot state stays in PostgreSQL `bytea` as RFC-0001 proposes; the separate snapshot bucket in the shared contracts doc is not used.

```sql
create table documents (
  id                     uuid primary key,
  workspace_id           uuid not null,
  title                  text not null check (length(title) between 1 and 120),
  owner_id               uuid not null,
  current_snapshot_version bigint not null default 0,
  state_bytes            int not null default 0,
  projection_status      text not null default 'OK' check (projection_status in ('OK','INVALID')),
  last_edited_at         timestamptz,
  thumbnail_key          text,
  deleted_at             timestamptz,
  created_at             timestamptz not null default now(),
  updated_at             timestamptz not null,
  version                bigint not null default 0
);
create index on documents (workspace_id, last_edited_at desc) where deleted_at is null;

create table document_grants (
  document_id   uuid not null references documents(id),
  subject_type  text not null check (subject_type in ('USER','CHANNEL','WORKSPACE')),
  subject_id    uuid not null,                 -- userId, channelId or workspaceId
  role          text not null check (role in ('EDITOR','VIEWER')),
  granted_by    uuid not null,
  granted_at    timestamptz not null default now(),
  primary key (document_id, subject_type, subject_id)
);
create index on document_grants (subject_type, subject_id);

create table snapshots (
  document_id     uuid not null references documents(id),
  version         bigint not null,
  state           bytea not null,
  projection      jsonb,
  schema_version  int not null,
  state_bytes     int not null,
  kind            text not null check (kind in ('AUTO','NAMED')),
  name            text,
  created_by      uuid,                         -- the user who named it; null for AUTO
  editor_ids      uuid[] not null default '{}',
  yjs_version     text not null,
  stream_id       text,                         -- last Redis stream entry covered
  created_at      timestamptz not null default now(),
  primary key (document_id, version),
  unique (document_id, stream_id)
);
alter table snapshots alter column state set storage external;  -- skip TOAST compression; Yjs state is already compact

create table comment_threads (
  id            uuid primary key,
  workspace_id  uuid not null,
  document_id   uuid not null references documents(id),
  page_id       text not null,
  anchor        jsonb not null,                 -- { "nodeId": "..." } or { "x": 120, "y": 80 }
  resolved_at   timestamptz,
  resolved_by   uuid,
  created_by    uuid not null,                 -- who started it
  created_at    timestamptz not null default now(),
  updated_at    timestamptz not null,
  version       bigint not null default 0
);
create table comments (
  id          uuid primary key,
  thread_id   uuid not null references comment_threads(id),
  author_id   uuid not null,
  body        text not null check (length(body) between 1 and 5000),
  edited_at   timestamptz,
  deleted_at  timestamptz,
  created_at  timestamptz not null default now()
);

create table exports (
  id               uuid primary key,
  workspace_id     uuid not null,
  document_id      uuid not null,
  snapshot_version bigint not null,
  format           text not null check (format in ('png','pdf')),
  page_id          text,
  status           text not null check (status in ('REQUESTED','COMPLETED','FAILED')),
  object_key       text,
  error            text,
  requested_by     uuid not null,
  created_at       timestamptz not null default now(),
  updated_at       timestamptz not null
);

create table workspace_settings (
  workspace_id           uuid primary key,
  collaboration_enabled  boolean not null default false,
  updated_by             uuid,
  updated_at             timestamptz not null
);
```

### Snapshot retention (decided 26 Dec 2026; resolves the RFC-0001 “snapshot history” question)

Keeping only the latest snapshot rules out restore and RFC-0001’s own rollback mitigation, while keeping every snapshot (one per 30 s of editing) multiplies storage. The proposal thins them out over time:

| Age | Auto snapshots kept |
| --- | --- |
| Under 1 hour | All |
| 1 hour to 7 days | The last one of each hour |
| 7 to 90 days | The last one of each day |
| Over 90 days | None (only the latest and named versions) |

The latest snapshot and every named version are always kept. An hourly job in the worker role applies `SnapshotRetentionPolicy`, and skips workspaces under legal hold. The Worker’s daily retention run removes deleted documents through `CanvasRetention`, and erases comments that were deleted as long ago. An hourly job in the app role deletes exports of more than 7 days old with their files; a lifecycle rule on the bucket is only a safety net.

### Limits

| Limit | Value | When exceeded |
| --- | --- | --- |
| Stored state size | 10 MB soft, 20 MB hard | Over 8 MB: banner in the editor. Over 10 MB: stored; sync gets a `413` so that it alerts, and `PUT /state` answers `overSoftLimit: true`. Over 20 MB: refused; sync keeps buffering in Redis and alerts |
| Projection size | 5 MB | Projection dropped, `projection_status = INVALID`, indexing skipped |
| Editors at once | 25 | Enforced by sync (view-only beyond) |
| Grants per document | 200 | 422 `TOO_MANY_GRANTS` |

## Events

| Event | Published when | Notes |
| --- | --- | --- |
| `CanvasUpdated` | A snapshot is stored (sync or single-user save), or a document is created, renamed or duplicated | Carries `plainText` from the projection, so the search indexer needs no further call |
| `DocumentDeleted` | Soft delete | Worker removes search entries and thumbnails |
| `DocumentShared` | Grants add users (directly or via a channel) | Worker sends `DOC_SHARED` notifications. One event per role. Sharing with the whole workspace notifies nobody |
| `CommentCreated` | A thread is started or gets a reply | Worker sends `MENTION` and `THREAD_REPLY` notifications to `notifyUserIds`: who is mentioned (`<@userId>`, as in chat) or takes part in the thread, except the author and who cannot open the document. An edit notifies nobody |
| `ExportRequested` | Export requested | Worker renders. Without an answer within 15 minutes the export fails |

Canvas consumes `ThumbnailCreated` (sets `thumbnail_key`) and `ExportCompleted` (updates the export) from `collab.jobs-results.v1`.

## Security

- Public endpoints run as the JWT user; unknown or unreadable documents return 404.
- `/internal/canvas/*` accepts only the canvas sync service token, checked by a dedicated Spring Security filter chain; the ingress also blocks `/internal`.
- The access check for a new sync connection is never served from cache (RFC-0001). The 60-second cache applies only to list and search filtering.
- Canvas trusts the sync service for *who* edited (`editorIds`) but treats projection content as untrusted input: schema-validated, size-limited, and never rendered as HTML.
- Single-user `PUT /state` is refused while collaboration is on, so two write paths never run at once.

### Redis messages to canvas sync

| Channel | Payload | Sent when |
| --- | --- | --- |
| `canvas:permissions-changed` | `{ documentId, userIds: [] \| null }` (`null` = everyone) | Grants change, ownership transfer, document deleted |
| `canvas:document-events` | `{ type, documentId, data }`, types `comment.changed`, `document.renamed`, `document.deleted`, `thumbnail.updated` | After the matching commit |
| `canvas:collab-flag-changed` | `{ workspaceId, enabled }` | Workspace setting changes |

Canvas sync also listens to `auth:access-changed` for workspace-level removals. All are published after the commit.

## Key flows

### Opening a document (collaboration on)

1. The web app calls `GET /api/v1/documents/{id}` and gets `collaborationEnabled = true` and `syncUrl`.
2. It connects to canvas sync with its access token (sync doc).
3. Sync calls `POST /internal/canvas/documents/{id}/access`; Canvas resolves access fresh and returns `EDIT`, `VIEW` or `NONE`.
4. If the document is not loaded on that sync pod, sync calls `GET /internal/canvas/documents/{id}/state` and replays newer updates from its Redis stream.

### Storing a snapshot

1. Sync posts state, projection and `meta` to `/internal/canvas/documents/{id}/snapshots`.
2. Canvas checks `baseVersion` equals `current_snapshot_version` (else 409 with the current version; sync merges and retries, see the sync doc) and that `streamId` is new (else returns the stored version).
3. `ProjectionInspector` validates the projection. Invalid: store the state anyway, `projection = null`, `projection_status = INVALID`, increment `canvas_projection_invalid_total`, log the document id.
4. In one transaction: insert the snapshot (version = current + 1), update `documents` (version, size, `last_edited_at`), publish `CanvasUpdated` (with `plainText` empty when the projection is invalid).
5. Return the new version; sync trims its Redis stream up to `streamId`.

### Permission change

1. An owner, editor or workspace admin calls `PUT /grants`. `ReplaceGrantsHandler` computes who gained, lost or changed access (expanding channel and workspace grants), saves, and publishes `DocumentShared` for gains.
2. After commit, Canvas publishes `canvas:permissions-changed` with the affected users (or `null` when a channel or workspace grant changed).
3. Each sync pod with the document open calls `access-batch` for its connected users and closes (`NONE`) or downgrades (`VIEW`) their connections.

Target: a removed user loses access to an open session within 5 seconds (decided 26 Dec 2026; resolves the RFC-0001 latency question). Audit: grant changes are written to the Auth audit log through `AuditApi`, so Kafka does not need to carry removals.

### Turning collaboration off and on

1. An admin calls `PUT /canvas-settings` with `collaborationEnabled = false`.
2. After commit, Canvas publishes `canvas:collab-flag-changed`. Every sync pod forces a snapshot of the workspace’s open documents, then closes those connections with close code `4409` (collaboration disabled).
3. Clients reload the document in single-user mode: `GET /state`, edit locally, `PUT /state` every 5 s of changes and on close, sending the full state, a client-built projection and `baseVersion`. On 409 the client fetches the latest state, applies it to its `Y.Doc` (Yjs merges), and retries.
4. Turning it back on needs no migration (RFC-0001): the next open goes through sync and loads the latest snapshot.

### Export

1. `POST /exports` creates a `REQUESTED` export for the latest snapshot version and publishes `ExportRequested`.
2. The Worker renders and publishes `ExportCompleted`; Canvas updates the export.
3. The client polls `GET /exports/{id}` every 2 s (up to 2 minutes) and downloads from the presigned URL.

## Configuration

| Variable | Default | Meaning |
| --- | --- | --- |
| `CANVAS_SYNC_PUBLIC_URL` | `/ws/canvas` on the host of `COLLAB_PUBLIC_URL` | Returned to clients as `syncUrl` |
| `CANVAS_STATE_SOFT_LIMIT_BYTES` | `10485760` | 10 MB |
| `CANVAS_STATE_HARD_LIMIT_BYTES` | `20971520` | 20 MB |
| `CANVAS_PROJECTION_LIMIT_BYTES` | `5242880` | 5 MB |
| `CANVAS_MAX_GRANTS` | `200` | Per document |
| `CANVAS_SUPPORTED_SCHEMA_VERSIONS` | `1` | Projection schema versions accepted (RFC-0001: current and previous) |
| `CANVAS_COLLAB_DEFAULT` | `false` | Flag value for new workspaces during Alpha and Beta |
| `CANVAS_BUCKET_EXPORTS` | `collab-exports` | Bucket for exports. The one for thumbnails is `ASSETS_BUCKET_THUMBNAILS` |
| `CANVAS_THUMBNAIL_URL_TTL`, `CANVAS_EXPORT_URL_TTL` | `PT1H`, `PT5M` | How long links to files work |
| `CANVAS_EXPORT_TIMEOUT` | `PT15M` | An export without an answer from the worker fails |
| `CANVAS_EXPORT_KEEP_FOR` | `P7D` | Then an export is deleted with its file |

## Errors and resilience

Expected failures reach `adapter.in.web` and `adapter.in.internal` as a `Left` and map to one problem-details `code` each:

| Error | Response |
| --- | --- |
| `InvalidRequest` | 400 `INVALID_REQUEST`, listing every invalid field |
| `NotPermitted` | 403 `NOT_PERMITTED` |
| `WorkspaceNotFound`, `SubjectNotFound` | 404 `WORKSPACE_NOT_FOUND`, `SUBJECT_NOT_FOUND` (someone or a channel to share with), with `subjectId` |
| `GuestCannotOwn` | 409 `GUEST_CANNOT_OWN` |
| `DocumentNotFound`, `VersionNotFound`, `ThumbnailNotFound`, `CommentNotFound`, `ExportNotFound` | 404 `DOCUMENT_NOT_FOUND`, `VERSION_NOT_FOUND`, `THUMBNAIL_NOT_FOUND`, `COMMENT_NOT_FOUND`, `EXPORT_NOT_FOUND` |
| `StaleBaseVersion` | 409 `STALE_BASE_VERSION`, with `currentVersion` |
| `OwnerAccessFixed`, `ThreadResolved` | 409 `OWNER_ACCESS_FIXED`, `THREAD_RESOLVED` |
| `StateTooLarge` | 413 `STATE_TOO_LARGE` |
| `TooManyGrants` | 422 `TOO_MANY_GRANTS` |
| `CollaborationOn` | 423 `COLLABORATION_ON` |

| Situation | Behaviour |
| --- | --- |
| Stale `baseVersion` from sync | 409 with `currentVersion`; sync merges and retries. |
| Snapshot retry after a timeout | Same `streamId` returns the stored version (idempotent). |
| Invalid projection | State stored, projection dropped, metric and log; editing is never blocked. |
| Kafka down | Snapshots still stored; `CanvasUpdated` waits in the outbox. |
| Redis down | Grants still change; sync may miss the change until its next access re-check (on reconnect or token refresh, at most 10 minutes). Alert on Redis errors. |
| Large snapshot reads | `JdbcClient` streams `bytea` to the response; never loaded through JPA. |

## Observability

- Metrics: `canvas_snapshots_stored_total`, `canvas_snapshot_store_seconds`, `canvas_snapshot_bytes` (histogram), `canvas_projection_invalid_total`, `canvas_snapshot_conflicts_total`, `canvas_access_checks_total{result}`, documents over the soft limit (gauge, not built yet).
- Logs: `documentId`, `workspaceId`, `snapshotVersion`; never projection content.

## Testing

- **Domain:** `AccessResolver` matrix (owner, user grant, channel grant, workspace grant, workspace owner, guest); ownership transfer; grant limits; retention thinning with a fake clock.
- **Application:** snapshot storing with stale base, duplicate `streamId`, invalid projection, a state over the soft limit (stored) and over the hard limit (not stored); permission-change computation of gained, lost and changed users.
- **Adapters:** internal API rejects user tokens and accepts the sync token; multipart snapshot upload of 10 MB; `bytea` streaming.
- **Contract with canvas sync:** a Pact (or plain recorded-request) test in `sync/` against `canvas-internal.yaml`, run in both builds.
- **Projection schema:** JSON Schema files in `contracts/canvas-projection/v1.json`, used by Canvas (validation) and by `packages/canvas-model` tests (generation), so both sides agree.

## Build and deploy

- Code: `app/src/main/java/com/<company>/collab/canvas/`, hexagonal layout from the shared contracts doc.
- Runs in the `app` role.

## Open questions

- [x] The snapshot retention tiers are approved (26 Dec 2026).
- [x] 5 seconds is approved as the permission revocation target (26 Dec 2026).
- [x] RFC-0001 asks whether sync should write PostgreSQL directly: no, it keeps the internal API. The [co-editing trial](<Collab app – co-editing trial.md>) measured 7 ms for the extra hop of an 8 MB snapshot, against 384 ms to make it.
- [x] Editors can share too, not just owners (decided 26 Dec 2026). Guests who are editors cannot, because they would reach people and channels that they cannot see. Deleting a document stays with the owner and workspace admins.
- [ ] Someone who leaves a channel keeps an open session on a document that was shared with it, until sync checks again when the token is refreshed (at most 10 minutes). Is that acceptable?
- [x] Comments send notifications, for replies in a thread and mentions (decided 26 Dec 2026).
- [ ] Images in a duplicate still belong to the original document, so the owner of the copy loses them with their access to the original. Should duplicating copy the files too?
