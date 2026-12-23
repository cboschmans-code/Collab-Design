# Collab app – Canvas sync service

Dec 21, 2026

## Summary

Canvas sync is the Node.js service from RFC-0001: it relays Yjs updates and awareness between browsers, makes every update durable in Redis before relaying it, and hands snapshots and JSON projections to the Canvas module. It holds no business rules; the Canvas module decides access and stores everything. This doc follows RFC-0001 and fills in the parts a builder needs; where the RFC is still open, the choice made here is marked **Proposed – confirm**.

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
| Redis | ioredis (Sentinel) | Update streams, cross-pod fan-out, locks, editor counts, control channels | Edits are refused; clients go read-only until Redis returns |
| OpenTelemetry Collector | OTLP | Traces, metrics, logs | Telemetry lost; service unaffected |

## Technology

| Item | Choice |
| --- | --- |
| Runtime | Node 24 LTS, TypeScript (strict), ESM |
| Yjs server framework | Hocuspocus 4.x (`@hocuspocus/server`), the RFC-0001 starting candidate, confirmed or replaced by the spike; used only through our own wrapper |
| Fan-out | `@hocuspocus/extension-redis` (it syncs instances but does not persist; persistence is ours) |
| Yjs | `yjs` 13.x, pinned to the same version as the web app through the pnpm catalog |
| JWT | `jose` (remote JWK set) |
| HTTP client | `undici` with timeouts and retries |
| Redis | `ioredis` |
| Logging and telemetry | `pino` (JSON), `@opentelemetry/sdk-node` |
| Tests | Vitest, Testcontainers for Node |

## Code structure

The same ports-and-adapters idea as the Spring modules, kept small:

```
sync/
  src/
    main.ts                     # wiring: config, adapters, Hocuspocus server
    domain/                     # pure logic, no I/O
      access.ts                 # access level -> read-only or reject
      snapshotPolicy.ts         # when to snapshot, when to force
      limits.ts                 # editor and size limits
      closeCodes.ts
    application/
      ports.ts                  # CanvasApi, UpdateLog, ControlBus, EditorRegistry, TokenVerifier, Clock
      openDocument.ts           # authenticate + load use cases
      storeSnapshot.ts
      handleAccessChange.ts
    adapters/
      canvasApi.ts              # HTTP client for /internal/canvas/*
      redisUpdateLog.ts         # Redis streams
      redisControlBus.ts        # pub/sub control channels
      redisEditorRegistry.ts
      joseTokenVerifier.ts
    hocuspocus/                 # inbound adapter: Hocuspocus extensions calling use cases
      authExtension.ts
      durabilityExtension.ts
      persistenceExtension.ts
      controlExtension.ts
      limitsExtension.ts
  test/
packages/canvas-model/          # shared with web/: Yjs schema, helpers, projection builder
```

Hocuspocus types never appear in `domain` or `application`.

## Protocol

Clients use `@hocuspocus/provider` (same major as the server) over `wss://<host>/ws/canvas`. The Hocuspocus document name is the canvas document id (UUID). Several documents can share one socket (multiplexing), which the web app uses when a canvas embeds another page as a separate document later.

### Connecting

1. The client opens the provider with `name = documentId` and `token = <access token>`. The token goes in Hocuspocus’s authentication message, never in the URL.
2. `authExtension.onAuthenticate`:
   1. Verify the JWT (`jose`, issuer, audience `collab`, expiry) against Auth’s JWKS (cached 10 minutes).
   2. Call `POST /internal/canvas/documents/{id}/access` with the user id.
   3. `NONE`, deleted document, or `collaborationEnabled = false` → reject (close code below).
   4. `VIEW` → `connectionConfig.readOnly = true`; Hocuspocus then ignores updates from this connection (RFC-0001: dropped and logged – our extension logs a counter, not every message).
   5. Put `{ userId, workspaceId, access, tokenExp }` in the connection context.
3. The editor limit is checked (Limits section). Over the limit → the connection becomes read-only and gets a `limit.editors` stateless message.
4. The server sends a `server.info` stateless message: `{ yjsVersion, protocolVersion, snapshotVersion }`. A client whose Yjs major or protocol version does not match reloads (RFC-0001 version skew).
5. Yjs sync handshake (state vectors, then missing updates) and awareness exchange.

### Token refresh during a session

The access token lives 10 minutes. Before it expires, the client fetches a new one and sends it on the open connection (Hocuspocus 4 `onTokenSync`; if the spike finds it unsuitable, a `token.refresh` stateless message instead). The server verifies it, re-checks access with Canvas, and updates `tokenExp`. A sweep every 15 s closes connections whose token expired more than 60 s ago (close code `4401`).

### Awareness

Awareness state per client: `{ user: { id, name, color }, cursor: { pageId, x, y } | null, selection: nodeId[], viewport: { pageId, x, y, zoom }, drag: { nodeIds, dx, dy } | null }`. The server overwrites `user.id` and `user.name` with values from the token context so clients cannot impersonate. Awareness is never stored (RFC-0001).

### Stateless messages

JSON, `{ "type": "...", "data": { ... } }`.

| Direction | `type` | `data` | Meaning |
| --- | --- | --- | --- |
| Server → client | `server.info` | `yjsVersion`, `protocolVersion`, `snapshotVersion` | Sent after connect |
| Server → client | `saved` | `snapshotVersion`, `at` | A snapshot was stored (drives the “Saved” indicator) |
| Server → client | `access.changed` | `access` | Downgraded to `VIEW`, or upgraded to `EDIT` |
| Server → client | `limit.editors` | `max` | Opened read-only because the editor limit is reached |
| Server → client | `size.warning` | `bytes`, `softLimit` | Document over 80% of the soft limit |
| Server → client | `comment.changed`, `document.renamed`, `thumbnail.updated` | As in Canvas’s `canvas:document-events` | Forwarded from Canvas |
| Server → client | `readonly.redis` | – | Redis unavailable; edits paused |
| Client → server | `flush` | – | Store a snapshot now (used before naming a version and before export); answered with `saved` |
| Client → server | `token.refresh` | `token` | Fallback if `onTokenSync` is not used |

### Close codes

| Code | Meaning | Client behaviour |
| --- | --- | --- |
| `1012` | Server restarting | Reconnect with backoff (provider default) |
| `4401` | Token missing, invalid or expired | Refresh the token, reconnect |
| `4403` | No access (any more) | Leave the canvas, show “You no longer have access” |
| `4404` | Document deleted | Leave, show a message |
| `4409` | Collaboration turned off for the workspace | Reload in single-user mode (Canvas doc) |
| `4413` | Update too large | Reload the document |
| `4426` | Incompatible client version | Hard reload of the web app |

## Durability

RFC-0001 makes the per-document Redis stream the durability point: an update is appended there before it is applied and relayed.

1. `durabilityExtension.beforeHandleMessage` inspects each incoming Yjs sync message. For update messages (sync step 2 and updates) from a writable connection, it `XADD`s the raw update to `canvas:stream:{documentId}` and awaits the reply.
2. Only then does Hocuspocus apply the update to the in-memory `Y.Doc` and relay it (locally and through the Redis extension to other pods).
3. If `XADD` fails, the extension rejects the message: the update is neither applied nor relayed, the connection is sent `readonly.redis`, and the client keeps the update locally. Yjs resends it after reconnect through the normal state-vector handshake.

Redis must run with AOF `appendfsync everysec`, so at most about one second of acknowledged updates is at risk if Redis itself dies; clients still hold those updates and resend them on reconnect.

**Spike item:** confirm `beforeHandleMessage` can await the write before Hocuspocus applies and relays the update. If not, implement the same logic in a small fork of Hocuspocus’s message handler behind our wrapper.

## Snapshots

| Setting | Value (RFC-0001 starting values) |
| --- | --- |
| Quiet period after the last update | 2 s (`debounce`) |
| Maximum time between snapshots while editing | 30 s (`maxDebounce`) |
| On last client disconnect | Always, before the document is unloaded (`unloadImmediately: false`) |
| Forced | On `flush`, on stream length over 5,000 entries or 5 MB, on shutdown, and when collaboration is turned off |

`persistenceExtension.onStoreDocument` (the Redis extension’s lock means only one pod stores a document at a time; RFC-0001 “short-lived Redis lock”):

1. `Read the stream (XRANGE from the last trimmed id) and apply every entry to the in-memory document, so updates written by other pods but not yet relayed are included. The last entry read is streamId; everything up to it is now in the document`.
2. Encode the state: `Y.encodeStateAsUpdate(doc)`.
3. Validate it: apply it to a fresh `Y.Doc` and check the state vectors match (RFC-0001 rollout mitigation). On mismatch: do not store, alert, keep the stream.
4. Build the projection with `buildProjection(doc)` from `packages/canvas-model`, validated against `contracts/canvas-projection/v1.json`. A failure sends `projection: null` and increments a metric; it never blocks storing.
5. `POST /internal/canvas/documents/{id}/snapshots` with `baseVersion` = the last stored version this pod knows.
6. On `409 { currentVersion }`: fetch the stored state, `Y.applyUpdate(doc, stored)` (Yjs merges; nothing is lost), and retry once with the new base.
7. On success: `XTRIM canvas:stream:{id} MINID <the id right after streamId>`, broadcast `saved`, record the version.
8. On failure: keep the stream, retry with backoff (2 s, 5 s, 15 s, then every 30 s). The oldest unsnapshotted update age is a metric with an SLO of 60 s (RFC-0001).

## Loading a document

`persistenceExtension.onLoadDocument`, run when the first client on a pod opens a document:

1. `GET /internal/canvas/documents/{id}/state` → apply to a new `Y.Doc`; remember `X-Snapshot-Version`.
2. `XRANGE canvas:stream:{id} - +` → apply every entry in order (entries already in the snapshot are harmless: Yjs ignores duplicates).
3. The document is ready for the sync handshake.

## Several sync pods

- Any client can land on any pod; there is no sticky routing (RFC-0001 open question, deferred until the spike measures Redis fan-out). The ingress just load-balances WebSocket upgrades.
- The Hocuspocus Redis extension relays updates and awareness between pods that have the document open.
- A pod keeps a `Y.Doc` only while it has clients for it, and unloads it after the final snapshot is confirmed.
- On `SIGTERM`: stop accepting connections, force snapshots of every loaded document, close connections with `1012`, exit within 30 s (`terminationGracePeriodSeconds: 45`).

## Redis keys

All prefixed `collab:` like the rest of the system. These replace the `canvas:*` placeholder row in the shared contracts doc.

| Key or channel | Type | TTL | Purpose |
| --- | --- | --- | --- |
| `canvas:stream:{documentId}` | Stream; fields `u` (update bytes), `c` (connection id), `t` (ms) | 7 days after last write (safety net) | Durability buffer, trimmed after each snapshot |
| `canvas:hp:*` | Hocuspocus Redis extension channels and locks (`prefix: "collab:canvas:hp"`) | Managed by the extension | Cross-pod fan-out, store lock |
| `canvas:editors:{documentId}` | Sorted set (connection id → expiry ms) | Entries refreshed every 20 s, expire after 60 s | Count of `EDIT` connections across pods |
| `canvas:permissions-changed` | Pub/sub | – | From Canvas |
| `canvas:document-events` | Pub/sub | – | From Canvas |
| `canvas:collab-flag-changed` | Pub/sub | – | From Canvas |
| `auth:access-changed` | Pub/sub | – | From Auth |

## Access changes

`controlExtension` subscribes to the control channels and acts only on documents loaded on its pod.

| Message | Action |
| --- | --- |
| `canvas:permissions-changed` `{ documentId, userIds }` | For connected users of that document (all when `userIds` is `null`), call `access-batch`. `NONE` → close `4403`. `VIEW` → set read-only, send `access.changed`. `EDIT` on a read-only connection → make writable (if under the editor limit), send `access.changed`. Target: within 5 s of the change. |
| `auth:access-changed` `{ userId, workspaceId }` | Re-check that user’s connections to documents of that workspace, as above. |
| `canvas:document-events` `document.deleted` | Close all connections to the document with `4404`; drop the stream. |
| `canvas:document-events` other types | Forward as stateless messages to the document’s clients. |
| `canvas:collab-flag-changed` `{ workspaceId, enabled: false }` | Force snapshots of that workspace’s documents, then close their connections with `4409`. |

## Limits (Proposed – confirm in the spike)

| Limit | Value | Behaviour |
| --- | --- | --- |
| Editors per document | 25 (`canvas:editors` count across pods) | Further connections open read-only with `limit.editors` |
| Viewers per document | 100 | Further connections are refused with `4403` and a `limit.viewers` reason |
| Single message size | 1 MB (`websocketOptions.maxPayload`) | Connection closed with `4413` |
| Document state | Warn at 8 MB (`size.warning`); Canvas soft limit 10 MB, hard limit 20 MB | Over the hard limit: alert; edits still buffered in Redis |
| Stream backlog | 5,000 entries or 5 MB | Forced snapshot |
| Documents per pod | Soft cap 2,000 loaded; readiness fails above it so new connections go elsewhere | – |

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
| `CANVAS_API_URL` | `http://collab-app:8080` | Canvas internal API |
| `AUTH_JWKS_URL`, `AUTH_TOKEN_URL` | – | Key set and client-credentials endpoint |
| `SYNC_CLIENT_ID`, `SYNC_CLIENT_SECRET` | – | Service credentials (Secret) |
| `REDIS_SENTINELS`, `REDIS_MASTER`, `REDIS_PASSWORD` | – | Same Redis as the app |
| `SNAPSHOT_DEBOUNCE_MS` | `2000` | Quiet period |
| `SNAPSHOT_MAX_DEBOUNCE_MS` | `30000` | Maximum interval |
| `STREAM_FORCE_ENTRIES`, `STREAM_FORCE_BYTES` | `5000`, `5242880` | Forced snapshot thresholds |
| `MAX_EDITORS`, `MAX_VIEWERS` | `25`, `100` | Per document |
| `MAX_MESSAGE_BYTES` | `1048576` | 1 MB |
| `MAX_LOADED_DOCUMENTS` | `2000` | Readiness threshold |
| `CANVAS_API_TIMEOUT_MS` | `3000` | Per call; snapshots `10000` |
| `OTEL_EXPORTER_OTLP_ENDPOINT`, `OTEL_SERVICE_NAME` | –, `canvas-sync` | Telemetry |

## Errors and resilience

The RFC-0001 failure table applies unchanged; implementation notes:

- Canvas API calls: `undici` with 3 s timeout, 2 retries with jitter for idempotent calls (access, load, snapshot with the same `streamId`), and a circuit breaker (`opossum`). While the breaker is open, new connections are refused with `1013` (try again later) and open sessions continue.
- Redis down: `durabilityExtension` rejects updates and sends `readonly.redis`; the pod turns not-ready so new connections go elsewhere if another pod still reaches Redis.
- Unhandled promise rejections are logged and counted; the process exits on uncaught exceptions and Kubernetes restarts it (documents are rebuilt from Canvas plus the stream).
- Pod memory: limit 2 GiB; readiness fails above 1.5 GiB heap used.

## Observability

OpenTelemetry metrics, traces and logs, as RFC-0001 requires:

- `sync_connections{access}`, `sync_documents_loaded`, `sync_updates_total`, `sync_update_bytes` (histogram), `sync_readonly_drops_total`.
- `sync_snapshot_seconds`, `sync_snapshot_failures_total`, `sync_snapshot_conflicts_total`, `sync_projection_failures_total`, `sync_oldest_unsnapshotted_seconds` (SLO under 60 s).
- `sync_relay_latency_seconds`: measured by a synthetic client in each environment that edits a test document every 10 s and times the echo through another pod (SLO p95 under 300 ms).
- `sync_canvas_api_seconds{call}`, `sync_redis_seconds{op}`, `sync_access_revocations_total`, `sync_revocation_latency_seconds`.
- Logs: `documentId`, `userId`, `connectionId`, `traceId`; never document content.
- Endpoints: `/healthz` (liveness), `/readyz` (Redis reachable, Canvas breaker closed, under document and memory limits), `/metrics` only if the OTLP exporter is off.

## Testing

From the RFC-0001 test plan, made concrete:

- **Unit (Vitest):** access to read-only or reject; close codes; snapshot policy (debounce, max, forced thresholds); 409 merge-and-retry; projection building for every node type, including malformed nodes; awareness user overwrite.
- **Integration (Testcontainers Redis, a stubbed Canvas API from `canvas-internal.yaml`):** connect, sync, edit, snapshot; view-only updates dropped; token expiry and refresh; permission revoked mid-session closes within 5 s; flag off closes with `4409` after a snapshot.
- **Durability:** two sync processes, two clients; kill one process with `SIGKILL` mid-edit; the surviving data (Canvas snapshot plus stream replay) contains every acknowledged update. Run 100 times in CI nightly.
- **Convergence:** property-based test (fast-check) with three clients applying random concurrent operations through two pods; all end with identical state and identical projections.
- **Load (before Beta):** k6 with xk6-websockets or a Node harness: 500 open documents, 25 editors on the hottest one, 2 pods; record relay latency, load time, memory per document, snapshot cost (the RFC spike measurements).
- **Contract:** recorded requests checked against `canvas-internal.yaml`, run in both the app and sync builds.

## Build and deploy

- Image: multi-stage Dockerfile, `node:24-slim` base, non-root user, `pnpm deploy --prod` output only.
- Helm chart `deploy/helm/collab-sync`: Deployment (min 2 replicas from Beta), Service, PodDisruptionBudget (`maxUnavailable: 1`), HPA on `sync_connections` (target 1,000 per pod) and CPU 70%, topology spread across nodes (and zones on AKS).
- Ingress: route `/ws/canvas` to the service, WebSocket upgrade allowed, idle timeout 120 s.
- Feature flag: the web app only connects when `collaborationEnabled` is true for the workspace (RFC-0001 `canvas-collaboration`).

## Open questions

- [ ] Spike: does Hocuspocus 4 let `beforeHandleMessage` await the stream write before relay, and does `onTokenSync` cover token refresh?
- [ ] Spike: Hocuspocus vs y-sweet vs yhub (RFC-0001 alternatives); this doc assumes Hocuspocus.
- [ ] Sticky routing by document id: deferred until the spike measures fan-out cost.
- [ ] Name the team that owns and is on call for this service (RFC-0001 approval checklist).
- [ ] Confirm the limits table after the spike.
