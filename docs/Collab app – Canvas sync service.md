# Collab app – Canvas sync service

Dec 21, 2026

## Summary

Canvas sync is the Node.js service from RFC-0001: it relays Yjs updates and awareness between browsers, makes every update durable in Redis before relaying it, and hands snapshots and JSON projections to the Canvas module. It holds no business rules; the Canvas module decides access and stores everything. This doc follows RFC-0001 and fills in the parts a builder needs; where the RFC is still open, the choice made here is marked **Proposed – confirm**.

Built on Dec 26, 2026.

## Responsibilities

- WebSocket endpoint `/ws/canvas`, one Yjs document per canvas, using the standard Yjs sync and awareness protocols.
- Authenticate each connection (JWT) and get the user’s access from Canvas on every connect.
- Write each incoming update to a per-document Redis stream before it is relayed (the durability point).
- Fan out updates and awareness to other sync pods through Redis.
- Build snapshots (Yjs state + JSON projection) on a debounce and on last disconnect, and store them through Canvas.
- Close or downgrade connections when access changes, collaboration is turned off, or a document is deleted.
- Forward document events (comments, rename, delete, thumbnail) to clients as stateless messages.

## Non-goals

- Merging logic (Yjs does it), permissions logic (Canvas), validation of document content (reported via the projection, never blocked).
- Chat or presence outside canvases.
- Rendering (thumbnails and exports belong to `canvas-render`, see the Worker doc).

## Dependencies

| Party | How | For | If unavailable (RFC-0001) |
| --- | --- | --- | --- |
| Canvas module (`/internal/canvas/*`) | HTTP with a service token | Access, load state, store snapshots | No new connections; open sessions continue; snapshots retry |
| Auth module | JWKS, client-credentials token | Verify user tokens, get the service token | Cached keys until they expire, then no new connections |
| Redis | ioredis (Sentinel) | Update streams, cross-pod fan-out, editor counts, control channels | Edits are refused; clients go read-only until Redis returns |
| OpenTelemetry Collector | OTLP | Traces, metrics, logs | Telemetry lost; service unaffected |

## Technology

| Item | Choice |
| --- | --- |
| Runtime | Node 24 LTS, TypeScript (strict), ESM |
| Yjs server framework | Hocuspocus 4.x (`@hocuspocus/server`), confirmed by the trial ([ADR](adr/261226-keep-hocuspocus-with-our-own-relay.md)); used only through our own wrapper |
| Fan-out | Our own relay over Redis pub/sub, not `@hocuspocus/extension-redis` |
| Yjs | `yjs` 13.x, pinned to the same version as the web app through the pnpm catalog |
| JWT | `jose` (remote JWK set) |
| HTTP client | The `fetch` of Node (which is undici) with timeouts and retries, and `opossum` as circuit breaker |
| WebSocket | `ws` |
| Redis | `ioredis` |
| Logging and telemetry | `pino` (JSON), `@opentelemetry/sdk-node`, with `@opentelemetry/instrumentation-undici` for the calls to Canvas |
| Tests | Vitest, Testcontainers for Node |

## Code structure

The same ports-and-adapters idea as the Spring modules, kept small:

```
sync/
  src/
    main.ts                     # configuration from the environment, signals
    start.ts                    # telemetry first, then the service
    service.ts                  # wiring
    http.ts                     # WebSocket endpoint, /healthz, /readyz, /metrics
    metrics.ts                  # every metric of the service; the rest is in packages/node-telemetry
    domain/                     # pure logic, no I/O
      access.ts  closeCodes.ts  messages.ts  refusal.ts  session.ts  snapshotPolicy.ts
    application/
      ports.ts                  # CanvasApi, UpdateLog, Seats, TokenVerifier, control messages
      gatekeeper.ts             # who may come in, and who may edit
      snapshots.ts              # from the log to snapshots, and back into memory
    adapters/
      canvasApi.ts              # HTTP client for /internal/canvas/*
      redis.ts                  # connections and subscriptions
      redisUpdateLog.ts         # Redis streams
      redisRelay.ts             # between pods
      relayProbe.ts             # times the relay
      redisControlBus.ts        # what Canvas and Auth publish
      redisSeats.ts             # editor and viewer counts
      joseTokenVerifier.ts
    hocuspocus/                 # inbound adapter: Hocuspocus extensions calling the application layer
      accessExtension.ts  durabilityExtension.ts  presenceExtension.ts
      relayExtension.ts  persistenceExtension.ts  rooms.ts
  test/
  load/                         # the load test
packages/canvas-model/          # shared with web/: Yjs schema, helpers, projection builder
```

The service has an HTTP server of its own and hands each socket to `Hocuspocus.handleConnection`. The server that comes with Hocuspocus gives hooks no access to the socket, which is needed for the close codes.

Hocuspocus types never appear in `domain` or `application`.

## Protocol

Clients use `@hocuspocus/provider` (same major as the server) over `wss://<host>/ws/canvas`. The Hocuspocus document name is the canvas document id (UUID, in lowercase: any other spelling is refused). Several documents can share one socket (multiplexing), which the web app uses when a canvas embeds another page as a separate document later.

### Connecting

1. The client opens the provider with `name = documentId` and `token = <access token>`. The token goes in Hocuspocus’s authentication message, never in the URL.
2. `authExtension.onAuthenticate`:
   1. Verify the JWT (`jose`, issuer, audience `collab`, expiry) against Auth’s JWKS (cached 10 minutes).
   2. Call `POST /internal/canvas/documents/{id}/access` with the user id.
   3. `NONE`, deleted document, or `collaborationEnabled = false` → reject (close code below).
   4. `VIEW` → `connectionConfig.readOnly = true`; Hocuspocus then ignores updates from this connection (RFC-0001: dropped and logged – our extension logs a counter, not every message).
   5. Put the session (user, workspace, access, seat, token expiry) in the connection context.
   6. A change that Canvas announces while this goes on makes the service check the access again when the connection is ready.
3. The editor limit is checked (Limits section). Over the limit → the connection becomes read-only and gets a `limit.editors` stateless message.
4. The server sends a `server.info` stateless message: `{ yjsVersion, protocolVersion, snapshotVersion }`. A client whose Yjs major or protocol version does not match reloads (RFC-0001 version skew).
5. Yjs sync handshake (state vectors, then missing updates) and awareness exchange.

### Token refresh during a session

The access token lives 10 minutes. A minute before it expires, the server asks for a new one, and the provider answers with what its `token` function returns (Hocuspocus 4 `onTokenSync`). The client may also send one by itself. The server verifies it, re-checks access with Canvas, and updates `tokenExp`. A sweep every 15 s closes connections whose token expired more than 60 s ago (close code `4401`).

### Awareness

Awareness state per client: `{ user: { id, name, color }, cursor: { pageId, x, y } | null, selection: nodeId[], viewport: { pageId, x, y, zoom }, drag: { nodeIds, dx, dy } | null }`. The server overwrites `user.id` and `user.name` with values from the token context so clients cannot impersonate. Clients also send back what they received about others: the state of another user is left out. Awareness is never stored (RFC-0001).

### Stateless messages

JSON, `{ "type": "...", "data": { ... } }`.

| Direction | `type` | `data` | Meaning |
| --- | --- | --- | --- |
| Server → client | `server.info` | `yjsVersion`, `protocolVersion`, `snapshotVersion` | Sent after connect |
| Server → client | `saved` | `snapshotVersion`, `at`, `flushId` | A snapshot was stored. Only the answer to a `flush` has the `flushId` of that one |
| Server → client | `access.changed` | `access` | Downgraded to `VIEW`, or upgraded to `EDIT` |
| Server → client | `limit.editors` | `max` | Opened read-only because the editor limit is reached |
| Server → client | `size.warning` | `bytes`, `softLimit` | Document over 80% of the soft limit |
| Server → client | `comment.changed`, `document.renamed`, `thumbnail.updated` | As in Canvas’s `canvas:document-events` | Forwarded from Canvas |
| Server → client | `readonly.redis` | – | Redis unavailable; edits paused |
| Client → server | `flush` | `flushId` | Store a snapshot now (used before naming a version and before export); answered with `saved`. The client waits until its edits are confirmed before it asks. Another snapshot may have been on its way already, without the last edits, so only the answer with the same `flushId` counts |

### Close codes

Close the WebSocket itself with these codes, and before `connection.close()` of Hocuspocus, which reaches the client as code 1000. Whoever is refused on connecting also gets the code as the reason of `onAuthenticationFailed` (`limit.viewers` when the viewer limit is reached). A message over the size limit is refused by the WebSocket library, with `1009`.

| Code | Meaning | Client behaviour |
| --- | --- | --- |
| `1012` | Server restarting | Reconnect with backoff (provider default) |
| `4401` | Token missing, invalid or expired | Refresh the token, reconnect |
| `4403` | No access (any more) | Leave the canvas, show “You no longer have access” |
| `4404` | Document deleted | Leave, show a message |
| `4409` | Collaboration turned off for the workspace | Reload in single-user mode (Canvas doc) |
| `1009` | A message over the size limit, refused by the WebSocket library | Do not reconnect by itself: the same message would be sent again. Tell the user |
| `4426` | Incompatible client version | Hard reload of the web app |

## Durability

RFC-0001 makes the per-document Redis stream the durability point: an update is appended there before it is applied and relayed.

1. `durabilityExtension.beforeSync` sees each incoming Yjs sync message before it is applied. For update messages (sync step 2 and updates) from a writable connection, it `XADD`s the raw update to `canvas:stream:{documentId}` and awaits the reply. One script adds and publishes it, so that nothing goes out that Redis refused to store. Updates that cannot be decoded are refused, and so is a first message (sync step 2) without news: it always has all deletions, and logging it would make a new version each time someone opens the canvas.
2. Only then does Hocuspocus apply the update to the in-memory `Y.Doc` and relay it (locally; the relay published it to the other pods together with the `XADD`).
3. If `XADD` fails, the extension rejects the message: the update is neither applied nor relayed, the connection is sent `readonly.redis`, and the client keeps the update locally. The pod closes the WebSocket itself with `1013`: after an error in a hook, Hocuspocus closes only the document, and the client would not send the update again. Yjs resends it after reconnect through the normal state-vector handshake.

Redis must run with AOF `appendfsync everysec`, so at most about one second of acknowledged updates is at risk if Redis itself dies; clients still hold those updates and resend them on reconnect.

The [co-editing trial](<Collab app – co-editing trial.md>) showed that this works without a fork. `beforeSync` also runs for read-only connections, so the extension must skip those itself.

When someone gets to edit during a session, the server asks the client for what it is missing (sync step 1). Otherwise an edit that was refused earlier leaves a gap, and Yjs applies nothing of that client after it.

## Snapshots

| Setting | Value (from the trial) |
| --- | --- |
| Quiet period after the last update | 10 s (`debounce`) |
| Maximum time between snapshots while editing | 30 s (`maxDebounce`) |
| On last client disconnect | Always, before the document is unloaded (`unloadImmediately: false`) |
| Forced | On `flush`, on stream length over 5,000 entries or 5 MB, on shutdown, and when collaboration is turned off |

`persistenceExtension.onStoreDocument` (no lock: only the pod that received an edit schedules a snapshot, and the `409` of step 6 settles it when two pods store at once):

1. Read the stream (`XRANGE` from the last trimmed id) and apply every entry to the in-memory document, so updates written by other pods but not yet relayed are included. The last entry read is streamId; everything up to it is now in the document. With an empty log but edits of this pod that are in no snapshot it knows, it goes on with the id of its own last edit: another pod has stored them, which step 6 shows, or Redis has lost them.
2. Encode the state: `Y.encodeStateAsUpdate(doc)`.
3. Validate it: read the state vector from the encoded bytes (`Y.encodeStateVectorFromUpdate`) and check that it matches the document. Loading the bytes into a fresh `Y.Doc` finds more kinds of damage, but costs about a third of the CPU of a snapshot. On mismatch: do not store, alert, keep the stream.
4. Build the projection with `buildProjection(doc)` from `packages/canvas-model`, validated against `contracts/canvas-projection/v1.json`. A failure sends `projection: null` and increments a metric; it never blocks storing.
5. `POST /internal/canvas/documents/{id}/snapshots` with `baseVersion` = the last stored version this pod knows.
6. On `409 { currentVersion }`: fetch the stored state, `Y.applyUpdate(doc, stored)` (Yjs merges; nothing is lost), and retry with the new base, at most three times.
7. On success: `XTRIM canvas:stream:{id} MINID <the id right after streamId>`, broadcast `saved` to the clients of all pods, record the version. The empty stream stays: without it, a clock that is set back could give an id that Canvas already knows, and Canvas takes that for a repeat.
8. On failure: keep the stream, retry with backoff (2 s, 5 s, 15 s, then every 30 s). The oldest unsnapshotted update age is a metric with an SLO of 60 s (RFC-0001).

## Loading a document

`persistenceExtension.onLoadDocument`, run when the first client on a pod opens a document:

1. Subscribe to the updates of other pods for this document.
2. `XRANGE canvas:stream:{id} - +`. This must come before step 3: an entry leaves the stream only after it is in a snapshot. The other way round, an update that is stored and trimmed in between would be in neither.
3. `GET /internal/canvas/documents/{id}/state` → apply to a new `Y.Doc`; remember `X-Snapshot-Version`.
4. Apply every entry of step 2 in order (entries already in the snapshot are harmless: Yjs ignores duplicates).
5. The document is ready for the sync handshake. If the stream was not empty, schedule a snapshot: a pod that crashed may have left the entries.

Each pod also checks the streams of its open documents every 30 s, and stores a document whose oldest entry is older than 60 s. Otherwise nobody stores what a crashed pod left in a document that is open elsewhere.

Every 5 minutes, each pod also looks for streams of documents that it does not have open. When the oldest entry is over 5 minutes old, it loads and stores the document. Without this, what a crashed pod left in a document that nobody opens again would expire with the stream after 7 days. The stream of a deleted document is dropped.

## Several sync pods

- Any client can land on any pod; there is no sticky routing (RFC-0001 open question; the [co-editing trial](<Collab app – co-editing trial.md>) met the latency target without it). The ingress just load-balances WebSocket upgrades.
- Our own relay passes updates and awareness between pods that have the document open. An update is published together with its `XADD`; the stream decides whether it succeeded. A pod whose Redis connection was lost subscribes again and then replays the stream, because pub/sub keeps nothing. A pod that opens a document asks the others for their awareness.
- A pod keeps a `Y.Doc` only while it has clients for it, and unloads it after the final snapshot is confirmed.
- On `SIGTERM`: stop accepting connections, force snapshots of every loaded document, close connections with `1012`, exit within 30 s (`terminationGracePeriodSeconds: 45`).

## Redis keys

All prefixed `collab:` like the rest of the system. These replace the `canvas:*` placeholder row in the shared contracts doc.

| Key or channel | Type | TTL | Purpose |
| --- | --- | --- | --- |
| `canvas:stream:{documentId}` | Stream; fields `u` (update bytes), `e` (user id of the editor, for the version history) | 7 days after last write (safety net) | Durability buffer, trimmed after each snapshot |
| `canvas:fan:{documentId}` | Pub/sub channel | – | Updates and awareness between pods |
| `canvas:editors:{documentId}` | Sorted set (connection id → expiry ms) | Entries refreshed every 20 s, expire after 60 s | Count of `EDIT` connections across pods |
| `canvas:viewers:{documentId}` | Sorted set, as above | As above | Count of viewers across pods |
| `canvas:permissions-changed` | Pub/sub | – | From Canvas |
| `canvas:document-events` | Pub/sub | – | From Canvas |
| `canvas:collab-flag-changed` | Pub/sub | – | From Canvas |
| `auth:access-changed` | Pub/sub | – | From Auth |

## Access changes

`controlExtension` subscribes to the control channels and acts only on documents loaded on its pod.

| Message | Action |
| --- | --- |
| `canvas:permissions-changed` `{ documentId, userIds }` | For connected users of that document (all when `userIds` is `null`), call `access-batch`. `NONE` → close `4403`. `VIEW` → set read-only, send `access.changed`. `EDIT` on a read-only connection → make writable (if under the editor limit), send `access.changed`. Target: within 5 s of the change. When Canvas does not answer, it is asked again every 5 s; until then everyone stays. |
| `auth:access-changed` `{ userId, workspaceId }` | Re-check that user’s connections to documents of that workspace, as above. Without a user (null), everyone’s: the workspace was deleted. |
| `canvas:document-events` `document.deleted` | Close all connections to the document with `4404`; drop the stream. |
| `canvas:document-events` other types | Forward as stateless messages to the document’s clients. |
| `canvas:collab-flag-changed` `{ workspaceId, enabled: false }` | Make its connections read-only, force snapshots of that workspace’s documents, then close their connections with `4409`. |

## Limits

Confirmed or changed after the [co-editing trial](<Collab app – co-editing trial.md>).

| Limit | Value | Behaviour |
| --- | --- | --- |
| Editors per document | 25 (`canvas:editors` count across pods) | Further connections open read-only with `limit.editors` |
| Viewers per document | 100 | Further connections are refused with `4403` and a `limit.viewers` reason |
| Single message size | 10 MB (`websocketOptions.maxPayload`): everything someone did offline comes in one message | Connection closed with `1009` |
| Document state | Warn at 8 MB (`size.warning`); Canvas soft limit 10 MB, hard limit 20 MB | Over the hard limit: alert; edits still buffered in Redis |
| Stream backlog | 5,000 entries or 5 MB | Forced snapshot |
| Documents per pod | Soft cap 400 loaded; readiness fails above it so new connections go elsewhere | – |

## Canvas data model (`packages/canvas-model`)

The Yjs schema is shared by the web app and sync. RFC-0001 leaves it to Frontend; this is the proposed v1, aligned with the PixiJS editor and the launch elements (rectangles, ellipses, text, images, frames, connectors). Comments live in the Canvas module, not in the document.

```ts
// Y.Doc top-level types
doc.getMap('meta')    // { schemaVersion: 1 }
doc.getArray('pageOrder')  // Y.Array<string>  page ids in order
doc.getMap('pages')   // Y.Map<pageId, Y.Map>   { id, name, background }
doc.getMap('nodes')   // Y.Map<nodeId, Y.Map>   all shapes of all pages

// node Y.Map fields
type NodeBase = {
  id: string;              // nanoid(12)
  pageId: string;
  parentId: string | null; // frame id, or null for top level
  type: 'rect' | 'ellipse' | 'text' | 'image' | 'frame' | 'connector';
  name: string;
  x: number; y: number; width: number; height: number; rotation: number; // canvas units, rotation in degrees
  z: string;               // fractional index (fractional-indexing package) for stacking order
  opacity: number; visible: boolean; locked: boolean;
  style: { fill?: string; stroke?: string; strokeWidth?: number; cornerRadius?: number };
};
type TextNode = NodeBase & { type: 'text'; text: Y.Text; fontFamily: string; fontSize: number;
                             fontWeight: number; align: 'left' | 'center' | 'right'; lineHeight: number };
type ImageNode = NodeBase & { type: 'image'; assetId: string; fit: 'fill' | 'contain' | 'cover' };
type FrameNode = NodeBase & { type: 'frame'; clipContent: boolean };
type ConnectorNode = NodeBase & { type: 'connector';
  from: { nodeId: string; anchor: 'top' | 'right' | 'bottom' | 'left' | 'center' } | { x: number; y: number };
  to:   { nodeId: string; anchor: 'top' | 'right' | 'bottom' | 'left' | 'center' } | { x: number; y: number };
  arrowStart: boolean; arrowEnd: boolean };
```

`style` is a `Y.Map`, so two people can change the fill and the border at the same moment. Positions are relative to the frame that a node is in. A node turns around its centre. Connectors are never in a frame, their loose ends are points on the page, and their own `x`, `y`, `width` and `height` mean nothing: `connectorPath` works out where the line is. The first page always has the id `page-1`, or two people who open a new canvas would each make one. The fields come from browsers, so read nodes only with `readNode`, which checks them.

Rules: all nodes in one flat map (moving a node between frames only changes `parentId`, so concurrent moves cannot duplicate it); ordering by fractional index strings instead of arrays (concurrent reorders never conflict); every edit made by a user runs in one `doc.transact` with origin `local`; deleting a node also deletes its children and connectors attached to it, in the same transaction. The package exports typed helpers (`createNode`, `moveNodes`, `deleteNodes`, `setText`, ...) so neither side writes raw maps.

## Projection (`schemaVersion: 1`)

`buildProjection(doc)` in `packages/canvas-model` produces the RFC-0001 shape, extended with geometry so thumbnails and future server-side features can use it:

```json
{
  "documentId": "...",
  "schemaVersion": 1,
  "pages": [
    { "id": "p1", "name": "Checkout",
      "layers": [
        { "id": "l1", "type": "frame", "name": "Checkout v2", "parentId": null,
          "bounds": [0, 0, 1440, 900], "text": [] },
        { "id": "l2", "type": "text", "name": "Title", "parentId": "l1",
          "bounds": [80, 64, 400, 48], "text": ["Pay now"] },
        { "id": "l3", "type": "image", "name": "Logo", "parentId": "l1",
          "bounds": [80, 0, 120, 40], "assetId": "..." }
      ] }
  ]
}
```

Layers are listed in stacking order. Unknown node types or malformed fields are skipped and counted, never fatal. The JSON Schema lives in `contracts/canvas-projection/v1.json`; a schema change bumps `schemaVersion` and needs a backfill job (RFC-0001 upgrade strategy).

## Configuration

| Variable | Default | Meaning |
| --- | --- | --- |
| `PORT` | `8080` | WebSocket and HTTP (health, metrics) |
| `COLLAB_PUBLIC_URL` | – | Same as for the app: tokens must have `{COLLAB_PUBLIC_URL}/api/v1/auth` as issuer |
| `LOG_LEVEL` | `info` | |
| `CANVAS_API_URL` | `http://collab-app:8080` | Canvas internal API |
| `AUTH_JWKS_URL`, `AUTH_TOKEN_URL` | – | Key set and client-credentials endpoint |
| `SYNC_CLIENT_ID`, `SYNC_CLIENT_SECRET` | – | Service credentials (Secret) |
| `REDIS_SENTINELS`, `REDIS_MASTER`, `REDIS_PASSWORD` | – | Same Redis as the app |
| `SNAPSHOT_DEBOUNCE_MS` | `10000` | Quiet period |
| `SNAPSHOT_MAX_DEBOUNCE_MS` | `30000` | Maximum interval |
| `STREAM_FORCE_ENTRIES`, `STREAM_FORCE_BYTES` | `5000`, `5242880` | Forced snapshot thresholds |
| `MAX_EDITORS`, `MAX_VIEWERS` | `25`, `100` | Per document |
| `MAX_MESSAGE_BYTES` | `10485760` | 10 MB |
| `MAX_LOADED_DOCUMENTS` | `400` | Readiness threshold |
| `CANVAS_API_TIMEOUT_MS` | `3000` | Per call; snapshots `10000` |
| `COLLAB_OTLP_ENABLED` | `false` | Whether telemetry is exported, as in the app. If not, `/metrics` shows the metrics |
| `OTEL_EXPORTER_OTLP_ENDPOINT`, `OTEL_SERVICE_NAME` | –, `canvas-sync` | Telemetry |
| `OTEL_RESOURCE_ATTRIBUTES` | – | The chart sets `service.instance.id` to the name of the pod |

## Errors and resilience

The RFC-0001 failure table applies unchanged; implementation notes:

- Canvas API calls: `undici` with 3 s timeout, 2 retries with jitter for idempotent calls (access, load, snapshot with the same `streamId`), and a circuit breaker (`opossum`). While the breaker is open, new connections are refused with `1013` (try again later) and open sessions continue.
- Redis down: `durabilityExtension` rejects updates and sends `readonly.redis`; the pod turns not-ready so new connections go elsewhere if another pod still reaches Redis.
- Unhandled promise rejections are logged and counted; the process exits on uncaught exceptions and Kubernetes restarts it (documents are rebuilt from Canvas plus the stream).
- Pod memory: limit 2 GiB; readiness fails above 1.5 GiB heap used. The image starts Node with `--max-old-space-size=1700`, because by itself Node would run out of memory before that.

## Observability

OpenTelemetry metrics, traces and logs, as RFC-0001 requires:

- `sync_connections{access}`, `sync_documents_loaded`, `sync_updates_total`, `sync_update_bytes` (histogram), `sync_readonly_drops_total`.
- `sync_snapshot_seconds`, `sync_snapshot_failures_total`, `sync_snapshot_conflicts_total`, `sync_projection_failures_total`, `sync_oldest_unsnapshotted_seconds` (SLO under 60 s).
- `sync_relay_latency_seconds` (SLO p95 under 300 ms): every pod logs and publishes a small update every 10 s, as it does with an edit, and times the answers of the other pods. This replaces the synthetic client of RFC-0001, which would need a user and a canvas in every environment. It is a round trip, but without the WebSocket to the browser. With one pod there is nothing to measure. `sync_relay_probe_failures_total` counts the times that Redis or another pod did not answer.
- `sync_canvas_api_seconds{call,outcome}`, `sync_redis_seconds{op,outcome}`, `sync_access_revocations_total`, `sync_revocation_latency_seconds`.
- These are the names in Prometheus. The unit is part of the name in the code (`sync.snapshot.seconds`), so that `/metrics` and the collector show the same.
- Ids of users and documents are never labels, because each value is a time series of its own. They are in the logs.
- The alerts are in `deploy/helm/collab-env/files/alerts.yaml`: edits not stored, a slow relay, pods that do not hear each other, a missing projection, and no metrics at all.
- Logs: `documentId`, `userId`, `connectionId`, `traceId`; never document content.
- Endpoints: `/healthz` (liveness), `/readyz` (Redis reachable, Canvas breaker closed, under document and memory limits), `/metrics` only if the OTLP exporter is off.

## Testing

From the RFC-0001 test plan, made concrete:

- **Unit (Vitest):** access to read-only or reject; close codes; snapshot policy (debounce, max, forced thresholds); 409 merge-and-retry; projection building for every node type, including malformed nodes; awareness user overwrite.
- **Integration (Testcontainers Redis, a stubbed Canvas API from `canvas-internal.yaml`):** connect, sync, edit, snapshot; view-only updates dropped; token expiry and refresh; permission revoked mid-session closes within 5 s; flag off closes with `4409` after a snapshot.
- **Durability:** two sync processes, two clients; kill one process with `SIGKILL` mid-edit; the surviving data (Canvas snapshot plus stream replay) contains every acknowledged update. Run 100 times in CI nightly (`CRASH_ROUNDS=100`; 12 times in the normal tests).
- **Convergence:** repeatable random test (`CONVERGE_ROUNDS`, 40 by default) with three clients applying random concurrent operations through two pods; all end with identical state and identical projections.
- **Load (before Beta):** `pnpm --filter @collab/sync load`, a Node harness that starts the real service: 500 open documents, 25 editors on the hottest one, 2 pods. See “Load test” below.
- **Telemetry:** the metrics on `/metrics`, and what a stand-in for the collector receives from a pod in a process of its own.
- **Contract:** `test/contract.test.ts` checks what sync sends, and the answers of its stand-in for Canvas, against `canvas-internal.yaml`. It also compares the requests with `contracts/recordings/canvas-internal.json`. `CanvasFlowTests` in the app sends those same bytes to the real endpoints. After a change on purpose, record again with `UPDATE_RECORDINGS=1 pnpm --filter @collab/sync exec vitest run contract`.

### Load test

Dec 26, 2026, on one computer with 8 cores, which also ran Redis and everyone who edits. Canvas was a stand-in. One person edits each of the other 499 canvases, and one looks on. Times are p50 / p95 / p99 in ms.

| | 25 editors | 25 editors and 100 viewers |
| --- | --- | --- |
| Connections | 1,023 | 1,123 |
| An edit reaches the others | 1.4 / 46 / 337 | 20 / 96 / 439 |
| An edit is confirmed | 0.9 / 24 / 280 | 22 / 81 / 477 |
| A cursor reaches the others | 1.0 / 17 / 125 | 18 / 64 / 332 |
| Opening a canvas, all 500 at once | 2,879 / 5,642 / 5,940 | 3,867 / 5,411 / 5,953 |
| CPU per pod | 0.7 core | 0.9 core |
| Memory per pod | 1.6 GB for 375 documents | 1.6 GB for 372 documents |
| Oldest edit not in a snapshot | 32 s | 30 s |

- Both targets are met: p95 under 300 ms, and every edit in a snapshot within 60 s. Nobody lost the connection.
- With 100 viewers this computer is nearly full. In an earlier run the simulated people themselves were too slow, and p95 was above 300 ms. Repeat it on the real cluster before Beta, with the people on other machines.
- Two pods hold 500 canvases with little to spare: memory comes close to the 2 GiB limit, and one core is the most that a pod can use.

## Build and deploy

- Image: multi-stage Dockerfile, `node:24-slim` base, non-root user, `pnpm deploy --prod` output only.
- Helm chart `deploy/helm/collab-sync`: Deployment (min 2 replicas from Beta), Service, PodDisruptionBudget (`maxUnavailable: 1`), and a preference to spread pods over nodes and zones.
- The HPA is off until `autoscaling.enabled`: 2 to 6 pods, at 70% CPU of the requested core. `autoscaling.connections` adds the target of 1,000 `sync_connections` per pod, but needs a metrics adapter in the cluster. It removes at most one pod per 5 minutes, after 15 quiet minutes, because everyone on that pod has to connect again.
- The HPA does not see memory. `MAX_LOADED_DOCUMENTS` makes a full pod not ready, and with many quiet canvases that happens before CPU or connections ask for another pod. Watch `sync_documents_loaded`.
- Ingress: route `/ws/canvas` to the service, WebSocket upgrade allowed, idle timeout 120 s.
- Feature flag: the web app only connects when `collaborationEnabled` is true for the workspace (RFC-0001 `canvas-collaboration`).

## Open questions

- [ ] Name the team that owns and is on call for this service (RFC-0001 approval checklist).
