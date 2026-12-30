# Collab app – Web frontend

Dec 21, 2026

## Summary

The web frontend is a React + TypeScript single-page app that also installs as a PWA (the mobile option at launch). It covers chat, the canvas editor, search, notifications and workspace admin. It talks REST to the Spring Modulith app, STOMP to Messaging for chat, and the Yjs/Hocuspocus protocol to canvas sync. Contracts are in **Collab app – shared contracts and conventions**; canvas sync behaviour is in **Collab app – Canvas sync service** and RFC-0001.

## Stack

| Concern | Choice |
| --- | --- |
| Language and build | TypeScript (strict), React 19, Vite |
| Routing | React Router 7 (data routers) |
| Server state | TanStack Query |
| Client state | Zustand (UI state, sockets, auth token) |
| Styling and components | Tailwind CSS; Radix UI primitives with shadcn/ui-style components kept in the repo |
| API client | `packages/api-client`: types from the OpenAPI specs (`openapi-typescript`) and `openapi-fetch` |
| Chat transport | `@stomp/stompjs` over native WebSocket |
| Canvas | PixiJS 8, `pixi-viewport`, `yjs`, `@hocuspocus/provider`, `y-indexeddb`, `fractional-indexing`, `packages/canvas-model` |
| Lists | `@tanstack/react-virtual` |
| Message rendering | `react-markdown` + `remark-gfm`, raw HTML disabled |
| Forms | React Hook Form + Zod |
| PWA | `vite-plugin-pwa` (Workbox), custom service worker code for push |
| i18n | `react-i18next`, English at launch (open question) |
| Tests | Vitest, React Testing Library, MSW, Playwright |

## Code structure

Features are vertical slices; they may import from `shared` and from a feature’s `index.ts`, never from another feature’s internals (enforced with `eslint-plugin-boundaries`).

```
web/
  src/
    app/                  # router, providers, boot (config, auth), error boundaries, layout
    shared/
      api/                # api-client instance, auth middleware, query keys, error mapping
      auth/               # token store, refresh scheduler
      realtime/           # ChatSocket (STOMP), event bus
      ui/                 # buttons, dialogs, menus, avatar, toasts
      lib/                # dates, ids, formatting, feature flags
    features/
      workspaces/  chat/  canvas/  assets/  search/  notifications/  admin/  settings/
    sw/                   # service worker additions (push, notification click)
  render/                 # render-only entry for canvas-render (see the Worker doc)
  public/
```

Inside `features/canvas`, the editor keeps a ports-and-adapters split so it can run with or without collaboration (see the canvas section).

## App shell

### Routes

| Path | Screen |
| --- | --- |
| `/` | Redirect to the last workspace, or the workspace picker |
| `/w/:slug` | Workspace home: sidebar (channels, DMs, canvases) and the last open channel |
| `/w/:slug/c/:channelId` | Channel; `?thread=:messageId` opens the thread panel; `?m=:messageId` scrolls to a message |
| `/w/:slug/canvas` | Canvas browser (grid of documents with thumbnails) |
| `/w/:slug/canvas/:documentId` | Canvas editor; `?page=:pageId`, `?node=:nodeId`, `?comment=:threadId` |
| `/w/:slug/search?q=` | Search results with kind filters |
| `/w/:slug/admin/*` | Members, invitations, canvas settings, legal hold, audit log (owners and admins) |
| `/settings/*` | Profile, notifications and push, sessions |

Notification `link` values from the Worker use these paths.

### Boot and auth

1. Load `/config.json` (per-environment runtime config: API base, sync URL, OTel endpoint, feature switches). No environment values are baked into the build.
2. Call `POST /api/v1/auth/refresh` with `credentials: "include"` and `X-Requested-With: collab`.
3. 401 → `window.location = /api/v1/auth/login?returnTo=<current path>`. 200 → keep the access token in memory (Zustand store, never `localStorage`) and the user in the Query cache.
4. Schedule a refresh 60 s before `expiresAt`. Refresh is single-flight: concurrent callers await the same promise. Tabs coordinate through a `BroadcastChannel("collab-auth")`: the tab that refreshes posts the new token so other tabs skip theirs (avoids refresh-token reuse races).
5. On every new token, push it to the open realtime connections: SEND /app/auth { token } on the chat socket, and token sync on each canvas provider. Neither needs a reconnect.
6. Sign-out: `POST /api/v1/auth/logout`, clear caches and stores, unsubscribe push for this browser, then navigate to the returned Keycloak `endSessionUrl`. Other tabs show “You are signed out” with a button to sign in: going to the login by themselves could sign them in again while Keycloak still has its session.

### API client

- One `openapi-fetch` client per spec from `packages/api-client`, sharing middleware that adds the bearer token, `traceparent` and `X-Request-Id`, and on 401 refreshes once and retries. After a 429 it waits as long as `Retry-After` says and sends the request again, at most twice, and only if that is 5 s or less.
- Errors are RFC 9457 problem details; `shared/api/errors.ts` maps `code` values to user messages.
- Query keys are built by factories per feature (`chatKeys.messages(channelId)`), never as inline arrays.
- Mutations that the user sees immediately (send message, react, rename) are optimistic with rollback on error.

### Real-time connections

| Connection | Library | Lifetime | Carries |
| --- | --- | --- | --- |
| Chat | `ChatSocket` (`@stomp/stompjs`) | One per tab while signed in | Messages, reactions, unread changes, presence, typing, notifications |
| Canvas | `HocuspocusProvider` | One per open canvas | Yjs updates, awareness, stateless messages |

`ChatSocket` connects with the `Authorization` header in `CONNECT`, uses 10 s heartbeats, reconnects with exponential backoff (1 s up to 30 s, with jitter), re-subscribes to the same destinations, and emits `reconnected` so features re-fetch what they may have missed. On `ERROR` with `TOKEN_EXPIRED` it refreshes the token first. When the page is hidden for over 10 minutes it disconnects; it reconnects on `visibilitychange`.

## Chat

### State

| Data | Where | Kept fresh by |
| --- | --- | --- |
| Channel list with unread and mention counts | Query `chatKeys.channels(wsId)` | `channel.activity`, `unread.changed`, `channel.*` events; re-fetch on reconnect |
| Messages of a channel | Infinite query `chatKeys.messages(channelId)`, pages of 50, newest first | `message.*`, `reaction.changed`, `thread.updated` on `/topic/channels/{id}` |
| Thread replies | Infinite query `chatKeys.replies(rootId)` | Same topic, filtered by `threadRootId` |
| Pending (unsent) messages | Zustand `outbox`, persisted to IndexedDB | Acks on `/user/queue/acks` |
| Presence | Zustand `presence` map per workspace | `presence.changed`; initial `GET /presence` |
| Typing | Zustand, entries expire after 5 s | `typing` events |
| Users | Query `usersKeys.byIds`, batched lookups (collect ids for 20 ms, one `GET /users?ids=`) | Rarely changes; stale time 10 min |

Socket events update the Query cache with `setQueryData`; a single `chat/realtime.ts` module maps each event `type` to a cache update, ignoring unknown types and duplicate `id`s (an LRU of the last 1,000 event ids).

### Viewing a channel

1. On route enter: subscribe to `/topic/channels/{id}` and load the newest page.
2. Render with `@tanstack/react-virtual` in reverse (newest at the bottom); keep the scroll anchored when older pages load at the top or new messages arrive while the user is scrolled up (show a “New messages” pill instead of jumping).
3. Group consecutive messages by author within 5 minutes; show day separators in the user’s time zone.
4. Mark read: when the newest message is visible and the window is focused, call `PUT /channels/{id}/read` (debounced 2 s).
5. On `reconnected`: fetch the loaded pages again, because edits, deletes and reactions may have been missed too. The server does not say when a subscription starts, so one second after subscribing or reconnecting also fetch `?after=<newest id in cache>` and merge. The presence list is fetched again at that moment too.
6. On route leave: unsubscribe from the topic (unread badges keep working through `/user/queue/events`).

### Composer and sending

- Textarea with Markdown shortcuts, `@` mention autocomplete (channel members first, then workspace), emoji picker, file attach (button, paste, drag and drop). `Enter` sends, `Shift+Enter` adds a line.
- Mentions are inserted as `<@userId>` in the text sent; the composer shows them as `@Name`.
- Send: generate `clientId` (UUIDv7), add to `outbox` and to the message list as pending, `SEND /app/channels/{id}/messages`. On ack, replace the pending item with the real message (match on `clientId`). On ack error or 10 s without an ack, mark as failed with Retry and Delete; retries reuse the same `clientId`, so the server never stores a duplicate.
- The outbox survives reloads (IndexedDB) and is flushed after reconnect.
- Edit (own messages, within 24 h), delete, react, reply in thread, copy link: from the message hover menu and keyboard shortcuts.

### Uploads

1. On attach, call `POST /api/v1/assets/uploads` (owner = the channel), then PUT the file to the presigned URL with `XMLHttpRequest` to show progress.
2. Call `POST /api/v1/assets/{id}/complete`, then poll `GET /api/v1/assets/{id}` every second until `READY` (up to 60 s), showing “Scanning…”.
3. The message can be sent only when all attachments are `READY`; `QUARANTINED` or `FAILED` attachments are shown in red and must be removed. A message may have files and no text.
4. Images show thumbnails (`/thumbnail?size=256&redirect=false`, cached by URL until near expiry); other files show name, size and a download button (`/download?redirect=false`).

## Canvas editor

The editor renders a Yjs document (schema in `packages/canvas-model`, described in the canvas sync doc) with PixiJS, and every user action becomes a Yjs transaction. Yjs is the only model: `DocumentView` and PixiJS follow it, and are never changed themselves.

### Structure

```
features/canvas/
  session/
    CanvasSession.ts        # owns Y.Doc, UndoManager, awareness, transport; one per open document
    DocumentView.ts         # follows the Y.Doc: checked nodes, layer order; what the scene, panels and tools read
    transport.ts            # port: SyncTransport { status, connect, flush, disconnect } and the events it reports
    hocuspocusTransport.ts  # adapter: collaboration on (HocuspocusProvider + y-indexeddb)
    restTransport.ts        # adapter: collaboration off (GET/PUT /documents/{id}/state)
  scene/
    CanvasStage.ts          # owns the Pixi application, and draws a frame only when something changed
    SceneGraph.ts           # keeps Pixi display objects like the nodes of one page
    renderers/              # rect, ellipse, text, image, frame, connector -> Pixi objects
    Viewport.ts             # pixi-viewport: pan, zoom (10%–3200%), culling
  interaction/              # pointer and keyboard -> commands, for every tool; hit testing, handles, snapping. No DOM or Pixi, so it can be tested alone
  overlay/                  # React layers above the canvas: text editing, cursors, comments, context menus
  panels/                   # layers, properties, pages, versions, comments, share, export
  commands.ts               # thin wrappers over canvas-model helpers, each through CanvasSession.edit
```

`CanvasSession` depends only on the `SyncTransport` port, so the same editor runs in collaboration mode and single-user mode, and shows older versions (a transport that just loads a snapshot). The render-only page for `canvas-render` needs no session: it draws a `DocumentView` with `SceneGraph`.

### Opening a canvas

1. `GET /api/v1/documents/{id}` → `myAccess`, `collaborationEnabled`, `syncUrl`.
2. Collaboration on: create `HocuspocusProvider({ url: syncUrl, name: documentId, token, document: ydoc })` plus `IndexeddbPersistence("canvas:" + userId + ":" + documentId, ydoc)` so unsynced edits survive a reload or a short offline period (RFC-0001 story 2). The copy is per user, because someone else on the same computer must not send those edits under their own name. Who can only view gets no copy. It is deleted on `4403`, `4404` and signing out.
3. Collaboration off: `GET /documents/{id}/state`, apply to the doc; save with `PUT /state` 5 s after the last change (30 s at most while someone goes on editing), when the tab is hidden and on leave, merging on 409.
4. Wait for `synced`, then render the first page (or `?page=`). Show a skeleton until then; a cached IndexedDB copy can render first, read-only, while syncing.
5. Handle `server.info`: reload the app if the Yjs major or protocol version differs.
6. Handle close codes as listed in the canvas sync doc (`4403` leave with a message, `4409` reopen in single-user mode, `4426` hard reload).

### Rendering

- `SceneGraph` uses `observeDeep` on `nodes` and batches changes per animation frame: create, update or destroy only the affected Pixi objects; re-sort a parent’s children only when a `z` changed.
- Frames are Pixi containers with an optional mask (`clipContent`); children are placed in their frame’s container by `parentId`.
- Text uses Pixi `Text` (bitmap fonts later if needed); while being edited it is hidden and a `textarea` bound to the node’s `Y.Text` (`overlay/textBinding.ts`) takes its place, so IME, selection and accessibility work. The fonts are our own: Noto Sans, Noto Serif and Noto Sans Mono, from `@fontsource-variable`, so that lines break at the same place for everyone and in exports. They are split by script and only loaded for the texts that need them (Latin is about 35 KB per font). A text waits for its font (`scene/fonts.ts`). Letters keep their exact width (`scene/preciseText.ts`), because some browsers round it to whole pixels. Scripts that these fonts lack, such as Chinese, come from the computer, and can still wrap differently. The rest of the app uses the font of the system.
- Images load through `/api/v1/assets/{id}/thumbnail?size=1024&redirect=false` at normal zoom and the original over 200% zoom, cached as Pixi textures.
- Connectors recompute their path when either end’s node moves (an orthogonal router in `canvas-model`, shared with the render page).
- Culling: only objects intersecting the viewport (plus a margin) are visible. Target: 60 fps panning with 2,000 nodes on a page on a 2022 office laptop.

### Tools and editing

| Tool | Key | Behaviour |
| --- | --- | --- |
| Select | `V` | Click, shift-click, marquee; move, resize (shift keeps ratio), rotate; arrow keys nudge 1 px (shift 10 px) |
| Hand | `H` / hold space | Pan |
| Rectangle, Ellipse | `R`, `O` | Drag to draw; click for 100 × 100 |
| Text | `T` | Click to create and start editing |
| Frame | `F` | Drag to draw; nodes drawn inside become children |
| Connector | `C` | Drag from a node to another node or a point; it hangs on the nearest side. An end can be dragged elsewhere later |
| Comment | `M` | Click on a node or the page, then write in the panel. Also for viewers |
| Image | `Shift+Ctrl+K` or drop a file | Upload (owner = the document), then place when `READY` |

Every gesture produces one transaction with origin `local` (a drag commits once on pointer up; while dragging, positions update in Pixi only and are broadcast through awareness as a preview). `Y.UndoManager` tracks origin `local` only, so undo never reverts other people’s edits; `Ctrl+Z`, `Ctrl+Shift+Z`. Copy and paste use the clipboard with a `application/x-collab-nodes+json` payload; pasted nodes get new ids. Locked nodes cannot be selected on canvas (only in the layers panel). Nodes that are dropped on a frame go into it. Pictures are left out when pasting into another canvas: who can open that one may not see them.

### Presence

Awareness carries the user’s cursor, selection and viewport (shape in the canvas sync doc), throttled to 20 updates/s. Others’ cursors render as an overlay with name labels in a stable colour per user id; others’ selections draw thin outlines. Clicking an avatar in the header follows that user’s viewport.

### Read-only

`VIEW` access, `limit.editors`, `readonly.redis` and an `access.changed` downgrade all switch the editor to read-only: tools other than Select and Hand are disabled, commands are blocked in `commands.ts`, and a banner says why.

The banner also tells when the connection is gone. Editing goes on then: the edits wait in the browser. When someone is downgraded while edits are still on their way, the canvas opens again without them, because the server refuses them.

### Sharing, versions, comments and export

- **Share dialog:** people, channels and the whole workspace, each as viewer or editor; the owner can pass the canvas on. `PUT /grants` takes the whole list, so every change first loads the list again, or it would undo what someone else changed. Nobody can change their own access here. Who may not share sees who has access.
- **Versions panel:** lists `GET /versions`. “Name this version” sends `flush`, waits for the answer, then `POST /versions`. That call gives the newest version another name when it has one already, so the panel asks first. Preview loads `GET /versions/{v}/state` into a separate read-only `Y.Doc`, in the place of the canvas. Restore: name the current state “Before restore”, unless it has a name, then make pages and nodes the same as in the version in one `local` transaction (`replaceContent` in `canvas-model`, which keeps the ids and leaves alone what does not differ). It syncs to everyone as an ordinary edit and can be undone by the restorer.
- **Comments:** pins anchored to a node (following it when it moves) or a point; a side panel lists threads and is where one writes. Viewers can comment too. A comment on a connector stays on its spot of the page. When the node is gone there is no pin, but the thread stays in the panel. CRUD over REST; live updates arrive as `comment.changed` stateless messages and invalidate the comments query. With collaboration off there are no such messages, so the app looks every 30 s. The address has `?comment=` for as long as a thread is open.
- **Export:** dialog for PNG or PDF, page and scale; sends `flush` first, then `POST /exports`, polls, downloads. One can close the dialog and come back.

## Search

- A global search box (`Ctrl+K`) opens a command palette: recent channels and canvases instantly (client-side), then server results from `GET /api/v1/workspaces/{wsId}/search?q=` after 250 ms of no typing.
- The full results page has tabs for messages, canvases and files, plus filters (channel, author, date). Snippets come with `<mark>` tags; the client renders them by splitting on `<mark>` and `</mark>` only, never as HTML.
- Clicking a result navigates with `?m=`, `?node=` or opens the file preview. A result does not say that a message is a reply: when `?m=` is not in the channel, the app asks `GET /api/v1/messages/{id}` and opens the thread.

## Notifications

- Bell with unread count in the header; panel lists `GET /api/v1/notifications` (infinite query); “Mark all read”.
- Live: `notification.created` arrives on `/user/queue/events` and is prepended to the cache.
- When the window is focused, no system notification is shown; the bell updates only. The Worker decides this from presence, not the service worker: browsers may withdraw a subscription whose pushes show nothing.
- A notification about the channel or thread that the user is looking at is marked as read at once. For a comment that means the thread is open: having the canvas open is not enough.

## PWA and web push

- `vite-plugin-pwa` with `injectManifest`: precache the app shell and hashed assets (of the canvas fonts only the Latin part); API and WebSocket traffic is never cached. Manifest: name, icons, `display: standalone`, theme colour.
- Updates: the new service worker waits; the app shows “A new version is available – Reload”. Version skew with canvas sync (`4426`) forces it.
- Push opt-in lives in Settings → Notifications (never prompted on first load): request permission, fetch `GET /notifications/vapid-public-key`, `pushManager.subscribe({ userVisibleOnly: true, applicationServerKey })`, then `POST /notifications/push-subscriptions`. Turning it off unsubscribes and calls `DELETE`. Every visit posts an existing subscription again, because the browser may have renewed it.
- The service worker’s `push` handler shows `{ title, body }` with `tag = link` (collapses repeats) and `data.link`; `notificationclick` focuses an open tab and navigates to the link, or opens a new window.
- iOS needs the app installed to the Home Screen for push; the settings page explains this when `navigator.standalone` is false on iOS.

## Workspace admin and settings

| Screen | Uses |
| --- | --- |
| Members | `GET /workspaces/{id}/members`, role change, remove (with “last owner” errors shown inline) |
| Invitations | Invite by email list, pending list, revoke |
| Canvas settings | `canvas-settings` toggle for collaboration, with a confirmation explaining that open canvases will reload |
| General | Name. Owners delete the workspace here, by typing its name; not during a legal hold |
| Deleted workspaces | On the page to choose a workspace (`/?choose`): what an owner can still restore |
| Legal hold | Owner only; reason required |
| Audit log | `GET /workspaces/{id}/audit?action=` |
| Profile | Display name, avatar (asset upload with owner `USER`), time zone |
| Sessions | List and sign out other sessions |

## Security

- Access token in memory only; refresh token is an `HttpOnly` cookie the app cannot read.
- No `dangerouslySetInnerHTML` anywhere (lint rule). Message Markdown is rendered without raw HTML; links get `rel="noopener noreferrer" target="_blank"` and only `http`, `https` and `mailto` schemes.
- Content Security Policy from the web container: `default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' blob: data: <storage public origin>; connect-src 'self' wss://<host> <storage public origin> <otel origin>; worker-src 'self' blob:; frame-ancestors 'none'`.
- Uploaded files are always downloaded, never opened inline from our origin (Assets sets `Content-Disposition: attachment`).
- Admin screens are hidden for non-admins, but the server enforces every rule; the client never relies on hidden UI.

## Performance targets

| Measure | Target |
| --- | --- |
| First load (app shell, cold cache, office network) | Under 2.5 s to interactive; initial JS under 300 KB gzipped |
| Canvas route chunk | Loaded on demand (PixiJS and Yjs are not in the initial bundle) |
| Switch channel (cached) | Under 100 ms |
| Canvas panning | 60 fps with 2,000 nodes on a page |
| Message list | Smooth scrolling through 10,000 loaded messages (virtualised) |

## Observability

The code is in `web/src/shared/telemetry`. It sends to `otelEndpoint` from `config.json`, and does nothing without it. The SDK is loaded after the first screen (19 KB compressed).

- **Requests:** calls of the API get a `traceparent`, so that a click and its backend spans form one trace. Of these, 10% is kept, as in the app, which follows our choice.
- **Measurements** are spans of their own, all of them kept: `page load` (until signed in and ready), `long task` (from 200 ms), `chat send` (until the ack or the message itself comes back, whichever is first, with the error code of the ack as outcome), `chat offline` and `canvas offline` (until connected again), `canvas open` (until `synced`). A new one is a name in `Measurement`.
- **Metrics** are made of those by the `span_metrics` connector of the collector: `traces_span_metrics_duration_seconds{span_name, outcome}`. Browsers send none themselves, because every tab would be a series of its own in Prometheus.
- **Errors** from the error screen, `window.onerror` and rejected promises are logs, with the screen, release (the build argument `RELEASE`), browser and user id. Each error goes once per page load, and at most 20.
- **Privacy:** never the message of an error, because browsers quote the text they were working on. Never a whole address: only its pattern, such as `/w/:slug/c/:id`. For this reason we do not use the ready-made instrumentations of OpenTelemetry, which would send search texts and signed addresses of files.
- **Collector:** browsers have an entrance of their own, `/otel` to port 4319, which takes only traces and logs and always names them `collab-web`. Nobody has to sign in for it, so the ingress must limit it. See `deploy/local/otel-collector.yaml`, and `ingress.browserTelemetry` in the `collab-env` chart, which is off by default.
- To read a stack, build the same release with `vite build --sourcemap`.

## Testing

- **Unit (Vitest):** realtime event-to-cache mapping, outbox retry with stable `clientId`, auth refresh single-flight and cross-tab coordination, `canvas-model` commands (create, move into frame, delete with children, z-order), snippet rendering.
- **Component (Testing Library + MSW):** composer (mentions, attachments states), channel list badges, members admin, versions panel.
- **Canvas scene:** `SceneGraph` tests with a headless Pixi renderer: Yjs changes create, update and remove the right display objects.
- **E2E (Playwright):** sign-in against a Keycloak test realm; two browser contexts chatting live; two contexts editing one canvas (concurrent moves converge, cursors visible, undo only reverts own changes); permission revoked closes the other context’s editor; offline for 30 s then reconnect merges; collaboration flag off reopens in single-user mode.
- **Visual:** the tests in `canvas-render/` draw sample documents with the `render/` entry and check sizes and colours at points in the picture, so thumbnail and export output is checked too. There are no reference pictures, because text differs per machine.

## Build and deploy

- `pnpm --filter web build` produces static files; a `collab-web` image (nginx-unprivileged) serves them with the CSP and cache headers: hashed assets `immutable` for 1 year, `index.html`, `config.json` and the service worker `no-cache`.
- The ingress routes `/` to `collab-web`, `/api` and `/ws/chat` to the app, `/ws/canvas` to sync.
- `config.json` is a ConfigMap mounted per environment.
- The `render/` entry is built in the same pipeline and copied into the `canvas-render` image.

## Open questions

- [ ] Languages at launch: English only, or also Dutch and French?
- [ ] Is there a company design system or brand guide to apply, or do we design from scratch on Tailwind + Radix?
- [ ] Should the PWA work offline beyond canvases (for example, read cached chat history)?
- [ ] Browser support: latest two versions of Chrome, Edge, Firefox and Safari – confirm.
