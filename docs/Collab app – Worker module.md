# Collab app – Worker module

Dec 21, 2026

## Summary

The Worker module does everything slow or deferred: search indexing, notifications, virus scanning and thumbnails for uploads, canvas thumbnails and exports, and retention clean-up. It is the `worker` package of the Spring Modulith app. Its Kafka consumers and scheduled jobs run only in the `worker` deployment; its read APIs (search, notifications) are served by the `app` deployment. It owns the `worker` schema. Shared rules are in **Collab app – shared contracts and conventions**. Errors follow [Use Vavr for domain validation and use case results](adr/261223-use-vavr-for-domain-validation-and-use-case-results.md).

## Responsibilities and non-goals

The Worker owns the search index, notification records, push subscriptions and job processing. It never writes another module’s tables: results go back through Kafka (`collab.jobs-results.v1`) or through module APIs.

Not in scope: email notifications, full-text search inside uploaded files (only file names), OpenSearch (later, behind the same search API).

## Dependencies

| Direction | Party | How | For |
| --- | --- | --- | --- |
| Consumes | `collab.messages.v1`, `collab.canvas.v1`, `collab.assets.v1`, `collab.workspaces.v1`, `collab.notifications.v1` | Spring Kafka | All jobs |
| Publishes | `collab.notifications.v1`, `collab.jobs-results.v1` | `KafkaTemplate` (direct, after the job’s own changes are committed) | Push requests, job results |
| Calls | `auth`, `messaging` (`ChannelAccess`, `ChannelDirectory`, `MessagingRetention`), `canvas` (`DocumentAccess`, `CanvasRetention`), `assets` (`AssetsApi`, `AssetRetention`) | In process | Access filtering, retention |
| Calls | PostgreSQL `worker` schema | JPA, `JdbcClient` | Search index, notifications |
| Calls | Redis | Lettuce | Presence check, `notification.created` on `chat:user:{userId}` |
| Calls | Object storage | AWS SDK v2 | Read uploads, write thumbnails and exports, purge |
| Calls | ClamAV (`clamd`) | TCP `INSTREAM` | Virus scanning |
| Calls | Canvas render service | HTTP (internal) | Canvas thumbnails and exports (see below) |
| Calls | Web push services | HTTPS, VAPID | Push delivery |

`worker` depends on the other modules; no module depends on `worker`.

## Jobs

| Job | Consumer group or schedule | Input | Output |
| --- | --- | --- | --- |
| Search indexer | `collab-worker-search` | Message, canvas, asset and workspace events | `search_entries` rows |
| Notifier | `collab-worker-notify` | `MessageCreated`, `DocumentShared` | `notifications` rows, Redis live event, `NotificationRequested` |
| Push sender | `collab-worker-push` | `NotificationRequested` | Web push |
| Asset processor | `collab-worker-assets` | `AssetUploaded` | Scan, metadata, thumbnails, `AssetProcessed`, file-name index entry |
| Canvas renderer | `collab-worker-canvas` | `ExportRequested` | The file, `ExportCompleted` |
| Canvas thumbnails | Every 2 s, without a lock | `CanvasUpdated`, through a sorted set in Redis | `ThumbnailCreated` |
| Retention | Daily 02:30 Europe/Brussels, ShedLock | Module retention APIs | Purged rows and objects |
| Clean-up | Hourly, ShedLock | Stale uploads, old `processed_events` and `search_removals` | Deleted rows |

## Domain model and ports

The Worker is mostly orchestration, so most of its logic sits in application services; the domain holds the few real rules.

### Aggregates

| Aggregate | Identity | Invariants |
| --- | --- | --- |
| `Notification` | `NotificationId` | Unique per user, source event and kind; can be marked read once |
| `PushSubscription` | Endpoint URL | Belongs to one user; removed when the push service answers 404 or 410 |
| `NotificationSettings` | `UserId` | Quiet hours need both start and end |

A `SearchEntry` is not an aggregate but a record of the `SearchIndex` port, because the index itself keeps its rules: only a newer `sourceVersion` may replace the content, and `kind` and container never change.

`PushSubscription` and `NotificationSettings` are created through `validateThenCreate`. Replays are not failures: an older `sourceVersion`, a notification that already exists or one that is already read returns `Right` and changes nothing.

### Errors

Most of what goes wrong here is infrastructure (ClamAV, the render service, push services, storage), so it stays an exception and is retried. The few expected failures are one sealed hierarchy in `domain.error`:

```java
public sealed interface WorkerError {
    sealed interface InvalidInput extends WorkerError {
        record InvalidQuietHours() implements InvalidInput {}        // needs both start and end
        record InvalidPushSubscription() implements InvalidInput {}  // also when it is not of a known push service
        record InvalidSearchQuery() implements InvalidInput {}
    }
    record WorkspaceNotFound() implements WorkerError {}                       // or the caller is no member
    record SourceObjectMissing(String objectKey) implements WorkerError {}
}
```

The use cases return `WorkerFailure` from `application.port.in`, without domain types and with every invalid input as an `InvalidRequest`. `WorkerFailures` maps the one to the other.

### Domain services

- `NotificationKindPolicy` – DM beats mention beats thread reply; builds title, body (200 chars) and link.
- `PushPolicy` – push or not, from presence, settings, quiet hours (in the user’s time zone) and throttling state.
- `SearchTextBuilder` – replaces mentions with names and trims document text to 100 KB.
- `SnippetSanitizer` – snippets of at most 200 characters, in which `<mark>` is only ever ours: the same words in the text itself are removed. A snippet is text, not HTML, so nothing is escaped.
- `RetentionSchedule` – cutoff dates from the rules table.

### Application services (inbound ports)

| Port | Use cases | Service |
| --- | --- | --- |
| `IndexMessageUseCase` | `IndexMessage`, from `MessageCreated` | `IndexMessageHandler` |
| `IndexEditedMessageUseCase` | `IndexEditedMessage`, from `MessageEdited` | `IndexEditedMessageHandler` |
| `IndexDocumentUseCase` | `IndexDocument`, from `CanvasUpdated` | `IndexDocumentHandler` |
| `RemoveFromIndexUseCase` | `RemoveFromIndex`, from `MessageDeleted`, `DocumentDeleted`, `AssetDeleted` | `RemoveFromIndexHandler` |
| `NotifyAboutMessageUseCase` | `NotifyAboutMessage`, from `MessageCreated` | `NotifyAboutMessageHandler` |
| `NotifyAboutSharedDocumentUseCase` | `NotifyAboutSharedDocument`, from `DocumentShared` | `NotifyAboutSharedDocumentHandler` |
| `NotifyAboutCommentUseCase` | `NotifyAboutComment`, from `CommentCreated` | `NotifyAboutCommentHandler` |
| `DeliverPushUseCase` | `DeliverPush`, from `NotificationRequested` | `DeliverPushHandler` |
| `ProcessAssetUseCase` | `ProcessAsset`, from `AssetUploaded` | `ProcessAssetHandler` |
| `GiveUpOnAssetUseCase` | `GiveUpOnAsset`, from `AssetUploaded` on the dead-letter topic | `GiveUpOnAssetHandler` |
| `ScheduleThumbnailUseCase` | `ScheduleThumbnail`, from `CanvasUpdated` | `ScheduleThumbnailHandler` |
| `RenderExportUseCase` | `RenderExport`, from `ExportRequested` | `RenderExportHandler` |
| `GiveUpOnExportUseCase` | `GiveUpOnExport`, from `ExportRequested` on the dead-letter topic | `GiveUpOnExportHandler` |
| `MarkNotificationsReadUseCase` | `MarkNotificationsRead`, from the API | `MarkNotificationsReadHandler` |
| `MarkAllNotificationsReadUseCase` | `MarkAllNotificationsRead`, from the API | `MarkAllNotificationsReadHandler` |
| `ChangeNotificationSettingsUseCase` | `ChangeNotificationSettings`, from the API | `ChangeNotificationSettingsHandler` |
| `AddBrowserUseCase` | `AddBrowser`, from the API | `AddBrowserHandler` |
| `RemoveBrowserUseCase` | `RemoveBrowser`, from the API | `RemoveBrowserHandler` |
| `SearchContent` | `search(user, workspace, query)` | `SearchContentHandler` |
| `QueryNotifications` | `list`, `settings` | `QueryNotificationsHandler` |
| `MakeNextThumbnail` | `makeNext`, a job | `MakeNextThumbnailHandler` |
| `RunRetention` | `runDaily`, `runHourlyCleanup` | `RunRetentionHandler` |

Results follow the shared contracts: jobs and commands return `Either<WorkerFailure, Void>`, except retention, indexing, notifying, push delivery and rendering, which have no failures that their caller has to know; `search` and the notification lists return `Either<WorkerFailure, T>`. An infected file is a `Right`: the scan did its work, and the result is published as `INFECTED`.

What changes something takes a command, as in the shared contracts. Most commands come from an event:

- An event that misses something, such as the title of a canvas, goes to the dead-letter topic at once, because a retry cannot help. `GiveUpOnAsset` and `GiveUpOnExport` need only ids, so an incomplete event still ends as `FAILED` and nobody keeps waiting.
- A message with only files has no text, so the commands about messages accept that.
- `AddBrowser` and `RemoveBrowser` leave the address and the keys of the browser out of `toString`: who has them can send it pushes.
- The handlers share `NotificationDelivery` (saves, tells the clients, asks for pushes, and then records the event), `IndexedText`, and `PictureLinks`. `FileIndexing` is no use case: `ProcessAssetHandler` calls it after a scan.

### Outbound ports and adapters

| Port | Adapter |
| --- | --- |
| `SearchIndex` (upsert, delete, query with ACL filter) | `adapter.out.persistence` (PostgreSQL full text); later an OpenSearch adapter behind the same port |
| `NotificationRecords`, `PushSubscriptionRecords`, `NotificationSettingsRecords` (below the repositories of the domain), `ProcessedEvents` | `adapter.out.persistence` |
| `PresenceLookup`, `PushThrottle`, `LiveNotifier`, `ThumbnailSchedule` | `adapter.out.redis`. Without Redis everyone counts as away, pushes are not throttled, and canvases get no new thumbnails |
| `PushGateway` | `adapter.out.webpush` |
| `VirusScanner` | `adapter.out.clamav` (clamd `INSTREAM`) |
| `ContentTypeDetector` | `adapter.out.tika` |
| `Thumbnailer` | `adapter.out.imaging` (libvips CLI, PDFBox) |
| `CanvasRenderer` | `adapter.out.render` (HTTP client for `canvas-render`) |
| `ObjectStore` | `adapter.out.s3` |
| `ScratchSpace` (temp files) | `adapter.out.files` |
| `WorkerMetrics` | `adapter.out.metrics` |
| `OwnRecords` (clean-up of the `worker` schema) | `adapter.out.persistence` |
| `JobResultPublisher`, `RenderResultPublisher`, `NotificationRequestPublisher` | `adapter.out.kafka` (Avro) |
| `ReadableContainers` | `adapter.out.modules` → `messaging.ChannelAccess`, `canvas.DocumentAccess` |
| `ChannelNames` | `adapter.out.modules` → `messaging.ChannelDirectory` |
| `Canvases` | `adapter.out.modules` → `canvas.CanvasSnapshots`, `assets.StoredFiles` |
| `CanvasSnapshots` | `adapter.out.modules` → `canvas` module API |
| `ModuleRetention` | `adapter.out.modules` → `MessagingRetention`, `CanvasRetention`, `AssetRetention` |
| `Workspaces` (legal holds, deleted workspaces), `WorkspaceMembers` (membership and slug), `UserDirectory`, `AuditTrail` | `adapter.out.modules` → `auth` |

Inbound adapters: `adapter.in.kafka` (one listener class per consumer group, `@Profile("worker")`, mapping Avro records to commands), `adapter.in.scheduling` (retention and clean-up, ShedLock, `worker` role), `adapter.in.web` (search and notification APIs, `app` role).

## Search

Search starts as PostgreSQL full-text search in the `worker` schema, behind an API that can later switch to OpenSearch without client changes. Users find messages, canvas documents (by title and text) and files (by name), filtered to what they can read.

### Index table

```sql
create extension if not exists unaccent;
create extension if not exists pg_trgm;

create table search_entries (
  id            uuid primary key,              -- same id as the source entity
  workspace_id  uuid not null,
  kind          text not null check (kind in ('MESSAGE','DOCUMENT','FILE')),
  container_id  uuid not null,                 -- channelId, documentId, or the asset's ownerId
  container_kind text not null check (container_kind in ('CHANNEL','DOCUMENT')),
  author_id     uuid,
  title         text,                          -- document title or file name
  body          text,                          -- message text or document plain text
  source_version bigint not null,              -- event time (ms); older updates are ignored
  created_at    timestamptz not null,
  updated_at    timestamptz not null,
  tsv           tsvector generated always as (
                  setweight(to_tsvector('simple', worker.f_unaccent(coalesce(title,''))), 'A') ||
                  setweight(to_tsvector('simple', worker.f_unaccent(coalesce(body,''))), 'B')) stored
);
create index on search_entries using gin (tsv);
create index on search_entries using gin (worker.f_unaccent(title) gin_trgm_ops);
create index on search_entries (workspace_id, kind, created_at desc);
create index on search_entries (workspace_id, created_at desc);
create index on search_entries (container_id);

-- What was deleted, so that an event that arrives late does not bring it back.
create table search_removals (
  id          uuid primary key,                -- of a message, document, file or workspace
  removed_at  timestamptz not null             -- the time of the event
);
```

The `simple` configuration (no stemming) is used because chat at the company mixes Dutch, French and English. `unaccent` needs an immutable wrapper function for the generated column; the migration defines `worker.f_unaccent(text)`.

### Indexing rules

| Event | Action |
| --- | --- |
| `MessageCreated` | Upsert a `MESSAGE` entry; `body` = text with `<@id>` mentions replaced by display names |
| `MessageEdited` | Update `body` if `source_version` is newer |
| `MessageDeleted` | Delete the entry |
| `CanvasUpdated` | Upsert a `DOCUMENT` entry with `title` and `plainText` if the event is newer. Not by `snapshotVersion`: a rename keeps it |
| `DocumentDeleted` | Delete the entry and `FILE` entries whose container is the document |
| Asset processed clean (in the asset processor) | Upsert a `FILE` entry with the file name. Not for avatars (`ownerType = USER`): they belong to no channel or document |
| `AssetDeleted` | Delete the entry. Files that the retention job purges were deleted before |
| `ChannelChanged` (archived) | No change; archived channels stay searchable |
| `WorkspaceDeleted` | No change: an owner can restore it, and nothing can fill the index again. Until then search answers 404, because nobody is a member. The retention job deletes the entries and records the removal |

Upserts use `insert ... on conflict (id) do update ... where search_entries.source_version < excluded.source_version`, so replays and reordering are harmless.

Every deletion is also recorded in `search_removals`. An upsert whose event is older than the removal of the entry, its container or its workspace does nothing. Without this, a `MessageCreated` that is replayed from the dead-letter topic, or a scan that ends after the file was deleted, would make deleted content findable again. The records are kept for 45 days, longer than the topics and their dead-letter topics.

### Query API

Served by the `app` deployment from `worker.web`; spec in `contracts/openapi/worker.yaml`.

`GET /api/v1/workspaces/{wsId}/search?q=&kind=&containerId=&authorId=&before=&after=&cursor=&limit=`

1. Check the caller is a workspace member. If not: 404 `WORKSPACE_NOT_FOUND`, as everywhere.
2. Get readable containers: `ChannelAccess.readableChannelIds(user, ws)` and `DocumentAccess.readableDocumentIds(user, ws)` (both cached 60 s).
3. Query `search_entries` with `tsv @@ websearch_to_tsquery('simple', f_unaccent(:q))` and `container_id = any(:readable)`, ranked by `ts_rank_cd` then newest. Entries whose `title` contains the query match too, and so do files with a similar name (trigram word similarity). For queries under 3 characters, a word in the `title` must start with the query. They rank below full-text hits. Of each of the two, only the newest 5,000 matches are ranked: a common word matches most of the index, and ranking all of that takes seconds. The full-text parser takes `invoice-2026.pdf` for one word, so a search for `invoice` would not find that file.
4. Return `{ items: [{ kind, id, containerId, title, snippet, authorId, createdAt }], nextCursor }`. Snippets come from `ts_headline` with `<mark>` tags, max 200 characters; the client renders only `<mark>`. The query has 1 to 200 characters. The cursor holds the rank, time and id of the last item.

Target: p95 under 300 ms with 5 million entries. If that slips, the OpenSearch switch replaces step 3 only. PostgreSQL must plan each search anew (`plan_cache_mode = force_custom_plan`): the plan it would reuse works out the search words again for every row.

## Notifications

Notifications are in-app first, with web push for people who are not looking at the app. Email is out of scope.

### Data model

```sql
create table notifications (
  id            uuid primary key,
  workspace_id  uuid not null,
  user_id       uuid not null,
  kind          text not null check (kind in ('MENTION','DM','THREAD_REPLY','DOC_SHARED')),
  title         text not null,               -- "Ada in #design"; "Ada" for a DM
  body          text not null,               -- first 200 chars, mentions resolved
  link          text not null,               -- a route of the web app, e.g. /w/{slug}/c/{channelId}?m={messageId}
  source_event_id uuid not null,
  read_at       timestamptz,
  created_at    timestamptz not null default now(),
  unique (user_id, source_event_id, kind)
);
create index on notifications (user_id, created_at desc);

create table push_subscriptions (
  id          uuid primary key,
  user_id     uuid not null,
  endpoint    text not null unique,
  p256dh      text not null,
  auth        text not null,
  user_agent  text,
  created_at  timestamptz not null default now(),
  last_success_at timestamptz
);

create table notification_settings (
  user_id       uuid primary key,
  push_enabled  boolean not null default true,
  quiet_from    time,                          -- in the user's timezone
  quiet_to      time,
  updated_at    timestamptz not null
);

create table processed_events (
  consumer_group text not null,
  event_id       uuid not null,
  processed_at   timestamptz not null default now(),
  primary key (consumer_group, event_id)
);
```

### Notifier flow (`MessageCreated`)

1. Skip if `eventId` is already in `processed_events` for `collab-worker-notify`.
2. For each id in `notifyUserIds`: decide the kind (DM beats mention beats thread reply) and insert a `notifications` row; the unique key makes replays harmless.
3. Publish `notification.created` on Redis `chat:user:{userId}` so open clients update the bell at once.
4. If `presence:user:{userId}` is missing or `away`, publish `NotificationRequested` to `collab.notifications.v1`.
5. Record `processed_events`, last. If the Worker stops halfway, the event is handled again: step 2 finds the rows that exist, and the push sender recognises their ids. With the record in the transaction of step 2, those pushes would never be sent.

A link has the form `/w/{slug}/c/{channelId}?m={messageId}`, with `thread={rootId}&` before `m` for a reply, or `/w/{slug}/canvas/{documentId}`. Someone who is notified because of `@here` or `@channel` gets a `MENTION`; in a thread that they take part in, a `THREAD_REPLY`.

A comment in a canvas (`CommentCreated`) goes the same way: a `MENTION` for who it mentions, a `THREAD_REPLY` for the others in the thread, with the link `/w/{slug}/canvas/{documentId}?comment={threadId}`. Its push says “New comment in a canvas”.

`DOC_SHARED` notifications come from a `DocumentShared` canvas event, defined in the Canvas doc.

### Push sender (`NotificationRequested`)

1. Skip if the request is more than an hour old, or the user has `push_enabled = false`, is in quiet hours, or has no subscriptions.
2. Collapse bursts: at most one push per user per channel every 30 s (Redis key `push:throttle:{userId}:{containerId}`, TTL 30 s, holding the notification id so that a retry is not throttled); later ones in the window are dropped, the in-app record remains.
3. Send (RFC 8291 encryption and VAPID, keys from a Secret), payload `{ title, body, link, notificationId }`, TTL 1 hour, urgency `normal` (DMs `high`).
4. HTTP 404 or 410 deletes the subscription; 429, 5xx and no answer are retried by the consumer’s error handler. Redis remembers for an hour which subscriptions got the notification (`push:delivered:{notificationId}`), so a retry skips them. Other refusals are logged and not retried.

Pushes never contain message text, names of people or document titles, because they show on lock screens. The title is `New message in #channel`, `New direct message` or `A canvas was shared with you`, and the body is empty. The in-app notification does have the preview.

The encryption is our own code on top of the JDK, with the Nimbus library that `auth` uses for the VAPID token, and is tested with the example of RFC 8291. The `nl.martijndwars:web-push` library that this doc named before is no longer maintained and brings outdated cryptography libraries and a second HTTP client.

A browser may only register an endpoint of a known push service (`PUSH_SERVICE_HOSTS`): the Worker calls whatever address is registered, and otherwise a user could make it call our internal services.

### API

Served by the `app` deployment.

| Method and path | Behaviour |
| --- | --- |
| `GET /api/v1/notifications?unread=&cursor=` | Caller’s notifications across workspaces, newest first, with an `unreadCount` |
| `POST /api/v1/notifications/read` | Body `{ ids[] }` or `{ all: true }` |
| `GET /api/v1/notifications/settings` / `PUT` | Push on or off, quiet hours |
| `POST /api/v1/notifications/push-subscriptions` | Body = the browser’s `PushSubscription` JSON; upsert by endpoint. The endpoint goes over to the caller if someone else used this browser before |
| `DELETE /api/v1/notifications/push-subscriptions?endpoint=` | Remove (on sign-out or when the user turns push off) |
| `GET /api/v1/notifications/vapid-public-key` | Public key for `pushManager.subscribe` |

## Asset processing

For each `AssetUploaded`:

1. Stream the object from `collab-uploads` to a temp file (worker pods have a 2 GB `emptyDir`), computing SHA-256 on the way.
2. Scan with ClamAV: stream to `clamd` with `INSTREAM` (a `clamav` Deployment with a Service, signatures updated by `freshclam`; 60 s timeout).
3. If infected: publish `AssetProcessed { scanStatus: INFECTED }`, then delete the object, stop. In the other order, a job that fails in between would find no object when it is retried.
4. Detect the real content type with Apache Tika (`tika-core` detector, magic bytes only).
5. Images (PNG, JPEG, GIF first frame, WebP, under 50 megapixels): make 256 px and 1024 px WebP thumbnails (longest side, never enlarged, without metadata such as the location) with libvips (`vipsthumbnail` in the worker image), record width and height. PDFs: render page 1 with PDFBox at 150 DPI, then thumbnail the same way.
6. Upload thumbnails to `collab-thumbnails`, publish `AssetProcessed { scanStatus: CLEAN, thumbnailKeys, width, height, sha256, detectedContentType }`, and upsert the `FILE` search entry (not for `USER` assets).

Scan errors (ClamAV down, timeout) are retried by the error handler; after the retries the record goes to the dead-letter topic, where the Worker reads it back (group `collab-worker-assets-dlt`) and publishes `scanStatus: FAILED` so the asset does not hang. A missing object ends the same way.

A thumbnail that cannot be made, for example of a damaged image or a PDF with a password, does not fail the job: the file is clean, it just has no thumbnail.

## Canvas thumbnails and exports

RFC-0001 leaves thumbnails and exports open: rendering from the JSON projection would mean re-implementing the PixiJS renderer on the server. **Decided 26 Dec 2026:** render with the real frontend code in a headless browser, the first alternative the RFC lists.

`canvas-render` is a small internal Node service (`canvas-render/` in the pnpm workspace, its own Deployment, not exposed by the ingress) that runs Chromium through Playwright. It draws with `web/render/`, a page of its own that uses the scene code of the editor, without any editor UI.

- Chromium runs headless with WebGL in software (`--use-angle=swiftshader`). Each canvas gets a new page, so nothing of one can end up in the picture of another. Two are drawn at the same time per pod, 20 wait, and each may take 30 s.
- The page cannot reach the network: the service answers every request it makes, with its own files, the snapshot, and the pictures in `assetUrls`. Those must be at `S3_ENDPOINT`.
- It has no credentials and stores nothing, so it asks for no token. A NetworkPolicy lets only the Worker in. Chromium runs without its own sandbox, which containers do not allow.
- The image is Node on Debian with only headless Chromium, instead of the image of Playwright, which has three browsers and is a few times larger. The fonts come with the web app. Those in the image are for scripts that the web app’s fonts lack; `canvas-render/fonts.conf` says which one to use.

### API of canvas-render

`POST /render`, with JSON:

| Field | Meaning |
| --- | --- |
| `snapshot` | The Yjs state, base64 |
| `format` | `png` or `pdf`. SVG is not offered in v1 |
| `pageId` | Which page; the first one when it is not given |
| `scale` | Pixels per canvas unit, 0.5–4, default 1 |
| `frame` | `{ width, height }`: a PNG of exactly this size with the whole page in it, instead of `scale`. Enlarges at most 4 times |
| `assetUrls` | `{ assetId: presigned URL }`. A picture that is not in here, gone or damaged is a grey area, as in the editor |

A canvas of 2,000 shapes takes about 4 s and 1.3 GB, one of 20,000 about 10 s and 3.6 GB, on 2 CPUs. When memory runs out, the kernel stops the graphics process of Chromium. The page notices and the request fails with a 500, instead of answering with a picture that has parts missing.

It answers with the file: everything on the page, with a margin of 20 units, on the colour of the page. A PNG has at most 16,384 pixels on a side and 50 million in all; a larger one gets a smaller scale. A PDF is one page with the picture on it, where a canvas unit is 1/96 inch and `scale` only makes it sharper. Its text cannot be selected.

| Status and `code` | When | The Worker |
| --- | --- | --- |
| 400 `INVALID_REQUEST`, 413 `REQUEST_TOO_LARGE` | A fault of ours. At most 35 MB | Counts it as a failure, so that an alert tells |
| 422 `UNREADABLE_SNAPSHOT`, `PAGE_NOT_FOUND` | It can never be drawn | Reports it, and does not try again |
| 502 `PICTURE_UNAVAILABLE` | Storage did not answer | Tries again |
| 503 `BUSY`, 504 `TIMEOUT`, 500 `INTERNAL_ERROR` | – | Tries again |

`GET /healthz` and `GET /readyz` (is there a browser) are for Kubernetes.

### Thumbnails

1. A `CanvasUpdated` only puts the document in a sorted set in Redis, due right away or 60 s after its last thumbnail started. So the last edit always gets a thumbnail, there is at most one per document per minute, and thumbnails never hold up an export that someone waits for.
2. Every worker looks each 2 s for what is due and takes one at a time. Whoever takes a document has 5 minutes; after a crash it is due again.
3. It fetches the latest snapshot through `CanvasSnapshots`, has a picture of 2048 × 1280 drawn, makes that a WebP of 1024 × 640, stores it as `collab-thumbnails/{workspaceId}/{documentId}/1024.webp`, and publishes `ThumbnailCreated`.
4. After a failure it tries again in 1, 2, 4, 8 and 16 minutes. Then the document waits for its next change.

Everyone who can open a document sees its thumbnail, so that only shows files of the document itself. A picture that was pasted from another canvas is a grey area.

### Exports

1. `ExportRequested`: fetch that `snapshotVersion`, draw it, store it as `collab-exports/{workspaceId}/{exportId}.{png,pdf}`, publish `ExportCompleted` with `objectKey` or `error`.
2. The export shows the pictures that whoever asked for it may see. Originals up to 20 MB are drawn as they are, larger ones from their 1024 px thumbnail.
3. What fails is tried three more times, like every record. After that a listener on the dead-letter topic publishes `FAILED`. With 2 minutes per attempt this stays within the 15 minutes after which Canvas gives up. Canvas also deletes the files after 7 days.

The other RFC-0001 alternative, clients uploading a thumbnail when they close a document, needs no extra service but leaves exports and documents edited in single-user mode without a server path; it stays the fallback if the headless browser proves too heavy.

## Retention

The daily job calls each module’s retention API; modules delete their own rows, and call back to the Worker to delete the objects. They do that before the rows are gone: the other way round, a crash in between would leave files in storage that nobody finds again.

```java
// provided by messaging, canvas, assets (root package of each)
// Both purges return how much was purged; the first per workspace, for the audit log.
public interface MessagingRetention { Map<UUID, Integer> purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces);
                                      int purgeWorkspace(UUID workspaceId); }
public interface CanvasRetention    { Map<UUID, Integer> purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces, Consumer<List<String>> deleteObjects);
                                      int purgeWorkspace(UUID workspaceId, Consumer<List<String>> deleteObjects); }
public interface AssetRetention     { Map<UUID, Integer> purgeDeletedBefore(Instant cutoff, Set<UUID> skipWorkspaces, Consumer<List<String>> deleteObjects);
                                      int purgeWorkspace(UUID workspaceId, Consumer<List<String>> deleteObjects);
                                      int expireStaleUploads(Instant cutoff); }

// provided by auth
public interface WorkspaceRetention { Set<UUID> underLegalHold(); List<UUID> deletedBefore(Instant cutoff); void purge(UUID workspaceId); }
public interface AuditApi           { void record(UUID workspaceId, String action, Map<String, String> details); }
```

| Rule | Cutoff |
| --- | --- |
| Soft-deleted messages, documents and assets | 30 days after `deleted_at` |
| Workspaces deleted by the owner | 30 days, then every row and object of the workspace, including its audit log. Not avatars: they belong to people, who may be in other workspaces |
| Uploads never completed | 24 hours |
| `processed_events` | 14 days |
| `search_removals` | 45 days |
| Notifications | 90 days |

`skipWorkspaces` is every workspace under legal hold (from `WorkspaceRetention`). Each purge runs in batches of 1,000 rows per transaction. Counts per workspace are written to the Auth audit log as `RETENTION_PURGED`, through the `AuditApi` of the `auth` module (Proposed – confirm). Auth purges a deleted workspace last, so a run that fails halfway finds it again the next day. One module that fails does not stop the others.

## Configuration

| Variable | Default | Meaning |
| --- | --- | --- |
| `WORKER_CONCURRENCY_<GROUP>` | `3` | Listener threads per consumer group per pod |
| `CLAMD_HOST`, `CLAMD_PORT` | `clamav`, `3310` | ClamAV daemon |
| `CLAMD_TIMEOUT` | `PT60S` | Scan timeout, and how long each attempt waits for ClamAV to accept a connection. It takes longer to start than the retries last |
| `ASSETS_BUCKET_UPLOADS`, `ASSETS_BUCKET_THUMBNAILS` | As in the Assets doc | Buckets |
| `CANVAS_BUCKET_EXPORTS` | As in the Canvas doc | Bucket |
| `CANVAS_RENDER_URL` | `http://canvas-render:8080` | Render service |
| `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY`, `VAPID_SUBJECT` | – | Web push keys (P-256, base64url: the uncompressed point and the 32-byte number); subject is a `mailto:` address. A new pair makes every subscription useless |
| `PUSH_SERVICE_HOSTS` | `fcm.googleapis.com, *.push.services.mozilla.com, *.push.apple.com, *.notify.windows.com` | Push services that browsers may register |
| `RETENTION_CRON` | `0 30 2 * * *` | Daily retention run (Europe/Brussels) |
| `RETENTION_SOFT_DELETE_DAYS` | `30` | Purge delay. The app role uses it too, for how long a workspace can be restored |
| `NOTIFICATIONS_KEEP_DAYS` | `90` | Notification history |
| `WORKER_TMP_DIR` | `/tmp/worker` | Scratch space for files |

`canvas-render` has its own:

| Variable | Default | Meaning |
| --- | --- | --- |
| `S3_ENDPOINT` | – | The same as that of the Worker. Pictures only come from here |
| `RENDER_PAGES`, `RENDER_QUEUE` | `2`, `20` | How many canvases it draws at the same time, and how many may wait |
| `RENDER_TIMEOUT_MS` | `30000` | For one canvas |
| `COLLAB_OTLP_ENABLED`, `OTEL_EXPORTER_OTLP_ENDPOINT`, `OTEL_SERVICE_NAME` | `false`, –, `canvas-render` | Telemetry, as in canvas sync |
| `MAX_REQUEST_BYTES` | `36700160` | Largest request |
| `PAGE_DIR` | `/app/page` in the image | The build of `web/render/` |
| `PORT`, `LOG_LEVEL` | `8080`, `info` | – |

## Errors and resilience

- Every consumer is idempotent (unique keys, `source_version` checks, or `processed_events`). Kafka offsets are committed after the job’s transaction commits; results published after commit can repeat on redelivery, and their consumers are idempotent too.
- Retries: 3 attempts with 1 s, 5 s and 30 s backoff, then the dead-letter topic. A DLT message count above 0 raises an alert; an admin endpoint `POST /actuator/dlt/{topic}/replay` (management port of the worker only) sends them to `{topic}` again and returns `{ replayed }`. It reads up to what was there when it started, so what fails again waits for the next call. Every consumer group of the topic gets the record again, which is harmless because they are idempotent.
- Poison input goes straight to the DLT, without retries. Bad Avro fails before the use case runs. For a missing asset object the use case returns `Left(SourceObjectMissing)`, and the listener turns that one into a non-retryable exception.
- On the read APIs, `InvalidRequest` maps to 400 `INVALID_REQUEST` and `WorkspaceNotFound` to 404 `WORKSPACE_NOT_FOUND`.
- Long jobs (scans, renders) run with `max.poll.interval.ms` = 10 minutes so Kafka does not rebalance mid-job.
- If `canvas-render` is down, thumbnails lag and exports fail with `ExportCompleted { status: FAILED }` after retries; chat and editing are unaffected. The alerts `CollabThumbnailsFailing` and `CollabDeadLetters` tell.

## Observability

- Metrics: consumer lag per group (scaling signal), `worker_job_duration_seconds{task}`, `worker_job_failures_total{task}` (not `job`: Prometheus uses that label itself), `worker_dlt_messages_total{topic}`, `worker_push_sent_total{result}`, `worker_scan_infected_total`, `worker_retention_purged_total{kind}`, `search_query_seconds`.
- Traces continue from the `traceparent` Kafka header, so a message send and its notification show as one trace. `canvas-render` goes on with the trace of the worker.
- `canvas-render` has metrics of its own, on `/metrics` when they do not go to the collector: `render_seconds{format}` (with the time in the line), `render_failures_total{code}`, `render_canvases{state}` (drawing or waiting) and `render_browser_ends_total`. It never puts the address of a picture in a trace or log: that gives access to the file.

## Testing

- **Unit:** notification kind rules, push throttling, quiet hours across time zones, search query building and snippet sanitising, retention cutoffs and legal-hold skipping, invalid quiet hours as a `Left`.
- **Module:** `@ApplicationModuleTest` with PostgreSQL, Redis and Kafka Testcontainers plus Apicurio; publish Avro events and assert index rows, notifications and results. Replay the same events twice and assert no duplicates.
- **Asset pipeline:** ClamAV Testcontainer with the EICAR test file (must be quarantined), sample PNG, JPEG, WebP and PDF thumbnails, a mislabelled file.
- **Canvas rendering:** `CanvasRenderFlowTests` plays the part of `canvas-render`; the tests in `canvas-render/` draw documents in a real browser and look at the pixels.
- **Search:** seed 100,000 entries; check ACL filtering (a user never sees a channel they cannot read), accents (`cafe` finds `café`), mixed languages, and p95 under 300 ms on CI hardware.

## Build and deploy

- Code: `app/src/main/java/com/<company>/collab/worker/` `in the hexagonal layout from the shared contracts doc, with one sub-package per capability (search, notify, push, assetprocessing, canvasrender, retention) under domain.model, application.port and application.service`.
- Runs in the `worker` deployment of the `collab-app` image (which also contains `vips` and fonts for PDF rendering). Scale with KEDA on Kafka consumer lag: 1–6 pods, target lag 100 per partition.
- Additional deployments: `clamav` (the `collab-clamav` chart; 1 replica, 2 GB memory) and `canvas-render` (the `canvas-render` chart; 1 replica, 5 GB memory).

## Open questions

- [x] Thumbnails and exports are made by `canvas-render`, a new Node service (decided 26 Dec 2026), not in the browsers of users.
- [x] Should push notifications include message text, or only “New message in #channel”? Only the latter (2026-12-26).
- [ ] A notification keeps the first 200 characters of a message, also after that message was edited or deleted. Should it follow the message?
- [x] Should the web app bring its own fonts, so that everyone sees the same as in an export? Yes (2026-12-26).
- [ ] Is 90 days of notification history right?
- [ ] Add `DocumentShared` to the canvas events in the shared contracts doc (needed for `DOC_SHARED` notifications).
