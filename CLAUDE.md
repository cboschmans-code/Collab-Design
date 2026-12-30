# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Status

This repo holds the whole Collab app (Slack-style chat plus a Figma-style shared canvas), built from the specs in `docs/`. As of 2026-12-26 everything builds, starts and is wired together. All modules, `sync/`, `canvas-render/` and `web/` work.

- `auth` is built.
- `assets` is built.
- `canvas` is built.
- `messaging` is built. Its load test (`load/`) ran on one computer; repeat it on the cluster before launch.
- `worker` is built.
- `canvas-render/` is built.
- `sync/` is built. Its load test ran on one computer, with a stand-in for the app; repeat it on the cluster before Beta. It uses Hocuspocus, with our own relay between pods instead of its Redis extension (see the ADR). `sync/trial/` holds the code of the co-editing trial, which is not production code.
- `web/` is built. Texts are inline English until the languages at launch are decided.
- CI is in `.github/workflows/`, and runs on GitHub on every push. The repository is public. It builds no images for a registry and deploys nothing.

Update this file as parts are built.

## Which doc to read

Read the shared contracts doc first, then the doc of the component you are working on.

| Doc in `docs/` | Use it for |
| --- | --- |
| `Collab app – shared contracts and conventions.md` | Repo layout, layer rules, API conventions, tokens, roles, Kafka topics, Avro schemas, Redis keys, data conventions, common env vars |
| `Collab app – {Auth,Messaging,Canvas,Assets,Worker} module.md` | Each Spring module: API, domain model, endpoints, tables, flows, config, required tests |
| `Collab app – Canvas sync service.md` | The Node service, its protocol and close codes, and the Yjs document schema |
| `Collab app – Web frontend.md` | The React app |
| `Collab app – co-editing trial.md` | What the trial of the Canvas sync design measured and recommends |
| `Collab app system architecture.md` | Background and reasons for the stack |
| `adr/` | Decisions, as `{yymmdd}-{title}.md`; new ones are written with the `adr-writer` skill |
| `platform/versions.md` | Tracked versions and images of runtimes, servers and operators |
| `Collab app build phases.xlsx` | Build order and open decisions per phase |

- A contract used by more than one component is defined only in the shared contracts doc. Change it there first, then in code.
- "Proposed – confirm" items count as decided until someone changes them. "Open questions" are not decided: ask before building something that depends on one.
- Do not edit the `notified_*` fields in `platform/versions.md` by hand; the `check-platform-updates` skill uses them to avoid posting twice.

Where the docs disagree or are out of date:

- The architecture doc describes five Spring Boot services. They are now modules of **one** Spring Modulith application.
- Avro schemas go in `contracts/avro/`; the `libs/contracts/avro/` path in the shared contracts doc does not match its own repo layout.
- The specs cite RFC-0001 (canvas co-editing), approved on 2026-12-26, which is not in this repo.
- `docs/summary.md` is a snapshot of the folder from 2026-12-22, not an index.
- `<company>` in package names is `schippernaasttilde`, so the Java root package is `com.schippernaasttilde.collab`. In hostnames (`collab.<company>`) it is still a placeholder: the domain is not decided.

## Commands

Needs a JDK (25; Gradle downloads it when another version starts Gradle), Node 24, pnpm 12 and Docker. Integration tests, also those of `sync/`, use Testcontainers and fail without Docker.

```bash
# JVM: app/, contracts/
./gradlew build                                   # compile, Spotless check, all tests
./gradlew :app:test --tests '*ModularityTests'    # one test class; add .methodName for one test
./gradlew spotlessApply

# Node: sync/, canvas-render/, web/, packages/
pnpm install
pnpm build                                        # all packages, in dependency order; run once before the rest
pnpm test && pnpm lint                            # pnpm format fixes formatting
pnpm --filter @collab/sync exec vitest run <file> -t '<test name>'
CRASH_ROUNDS=100 CONVERGE_ROUNDS=400 pnpm --filter @collab/sync test   # after changing how sync stores or relays; VERBOSE=1 shows the logs of the pods
UPDATE_RECORDINGS=1 pnpm --filter @collab/sync exec vitest run contract   # after changing what sync sends to the app; then run CanvasFlowTests
pnpm --filter @collab/sync load                   # load test, about a minute; run it alone. VIEWERS=100 adds viewers
pnpm --filter @collab/load chat                   # load test of chat against the local stack, a minute; start it with deploy/local/load.compose.yaml (see there). Leaves its data behind. DEPLOY=1 replaces an instance meanwhile
pnpm --filter @collab/canvas-render exec playwright-core install --only-shell chromium   # once, for its tests; they use the built web/render
pnpm --filter @collab/web dev                     # http://localhost:5173, sends /api and /ws to the local stack
pnpm --filter @collab/web e2e                     # Playwright, against the running local stack; first: pnpm --filter @collab/web exec playwright install chromium

# Local stack: http://localhost:8000
node deploy/local/create-secrets.mjs               # once: the keys of the local stack, in deploy/local/secrets
docker build -t collab-app-base:local deploy/images/app-base   # once, and when the base changes
./gradlew :app:jibDockerBuild                     # app image into the local Docker daemon
docker compose up -d --build                      # everything; sync and web are built here
docker compose down                               # add -v to delete the data

# Helm
helm lint deploy/helm/<chart>
helm dependency build deploy/helm/collab-env      # after changing one of the charts it includes
helm template deploy/helm/collab-env --set ingress.host=<host>
promtool test rules deploy/helm/collab-env/files/alerts.test.yaml   # after changing an alert
```

JVM versions are in `gradle/libs.versions.toml`, Node versions in the catalog in `pnpm-workspace.yaml`. TypeScript stays on 5.9 until typescript-eslint and openapi-typescript support 7.

## Architecture

Four deployables from one monorepo (target layout is in the shared contracts doc):

- **`app/`**: one Spring Modulith application with modules `auth`, `messaging`, `canvas`, `assets`, `worker` and a `shared` kernel. One image runs in two roles, set by `COLLAB_ROLE`: `app` (REST, STOMP, event publication, Flyway migrations) and `worker` (Kafka consumers and scheduled jobs, no HTTP except actuator).
- **`sync/`**: Node service that relays Yjs updates. It holds no business rules: it asks the Canvas module for access over `/internal/*` and hands snapshots back to it.
- **`web/`**: React single-page app. It shares the Yjs schema with `sync/` through `packages/canvas-model`.
- **`canvas-render/`**: Node service that draws canvases in headless Chromium, for the thumbnails and exports of the worker. It opens `web/render/`, a page that draws with the scene code of the editor. The API is in the Worker doc.

### How data moves

- PostgreSQL is the system of record, with one schema per module and no foreign keys across schemas.
- **Redis carries what may be lost** (live fan-out, presence, caches). **Kafka carries what may not** (indexing, notifications, scans, exports). Every flow saves first, then delivers. Exception: the per-document Redis stream is the durability point for canvas edits, so sync must append an update there before applying or relaying it.
- Integration events are stored in the Namastack outbox (`modulith.outbox_record`) inside the saving transaction and reach Kafka after commit, in order per key. Module listeners go through Spring Modulith's event registry instead. Delivery is at least once, so consumers must be idempotent.
- The Worker never writes another module's tables. Results return through `collab.jobs-results.v1` or module APIs.
- Files go straight between browser and object storage through presigned URLs.
- The Java side never decodes Yjs. It stores the state as bytes plus a JSON projection that sync builds.

### Module dependencies

Everything may use `shared`, and every module may use `auth`. `messaging` and `canvas` use `assets`, never the reverse: `assets` defines the `AssetAccessPolicy` interface and they supply the beans. `canvas` also uses `messaging`. `worker` may use all modules, and nothing may depend on `worker`.

### Inside a module

Hexagonal, with DDD building blocks. The full layer table is in the shared contracts doc and is enforced by `ModularityTests` (Spring Modulith, ArchUnit, jMolecules). What is easy to get wrong:

- The module's root package is its public API: plain Java only, no domain or Vavr types.
- `domain` has no Spring, JPA or Jackson. JPA entities live only in `adapter.out.persistence`, mapped with MapStruct.
- To call another module, define a port in `application/port/out` and an adapter in `adapter/out/modules`. Never import the other module's API in the application layer.
- Every interface in `application/port/in` has `@UseCase`, and one class implements it, named after it: `QueryChatHandler` for `QueryChat`. `LayerRulesTests` checks both.
- Handlers make aggregates only through a class like `MessageFactory` in `domain/factory`, which gets what it needs injected (id, clock, policy) and calls the factory method on the aggregate. It has no business rules and no Spring annotation: the `config` class imports it. It never sees a port; `TokenCipher` shows what to do instead. `LayerRulesTests` checks who calls.
- In `auth`, `messaging`, `canvas` and `assets`, whatever changes something takes a command, such as `SendMessage` in `SendMessageUseCase`, and `SendMessageHandler` handles only that one. What handlers share is in a class of its own, such as `MessageTexts`. A command’s `validateThenCreate` checks only that everything is there (`Input`); limits and formats belong in the domain. Handlers do not validate. `worker` follows; add it to the two lists in `LayerRulesTests` then. Cleanup jobs take no command; `JOBS` there names them. A command with a token or cookie must hide it in `toString`.
- REST is OpenAPI-first: edit `contracts/openapi/<module>.yaml`, then implement the generated interface.

### What the scaffold enforces

- Only packages with `@ApplicationModule` are modules (`detection-strategy: explicitly-annotated`), because the Avro classes live in `com.schippernaasttilde.collab.events`. `ModularityTests` lists the modules by name.
- Annotate every new port, adapter and `application/service` package in its `package-info.java` with the jMolecules role; the hexagonal rules skip unannotated packages. The `domain` packages carry `@Application` too, so ports and adapters cannot use domain types: the application layer maps errors (`AssetFailures`) and stored records (`StoredAssetRepository`), by hand: MapStruct is for adapters only. A new mapper there needs a test in which all values differ, like `AuthRecordMapperTests`. `LayerRulesTests` checks the layers by package name, also where a label is missing.
- Get the caller with `CurrentUser.get()`. `/internal/**` only accepts a service token, everything else only a user's token.
- In-memory fakes of ports go in `app/src/testFixtures`. `SignInFlowTests` shows how to test against a real Keycloak and Redis.
- The application layer may not use `@Profile`. Services that must not run in the worker have no `@Service` and are imported by the module's `config` class, as in `AuthConfiguration`.
- REST controllers and anything else that must not run in the worker need `@Profile("app")`; consumers and jobs of the worker need `@Profile("worker")`.
- `RequestLimit` limits all REST calls of a user together, and `RateLimits` single actions. `PostgresTest` switches the general limit off by setting it high; a test that needs it uses `@DynamicPropertySource`, as in `RequestLimitTests`.
- In `web/`, `authorizedFetch` waits and tries again after a 429. If people run into the general limit, first look for a flood of requests in our own client.
- Migrations run per module, each with its own history table: `db/migration/__root` first, then `db/migration/<module>`. Qualify every table with its schema.
- Kafka values are Avro. Every `@Externalized` event implements `IntegrationEvent` and needs an `AvroMapping` bean, as in `AuthAvroMappings`. Without one it can never be sent, and it blocks later events with the same key. `TrustedAvroClasses` lets Avro load our event classes; test code that reads or writes them without Spring must call it. The mapping runs on every send attempt, so `eventId` must not be generated there: consumers use it to recognise repeats.
- What no handler catches, the server sends on to `/error`, where `UnexpectedErrorController` answers. The security rules must let that `ERROR` dispatch through, or a bug looks like a 401 or 403. MockMvc does not do this: test it over real HTTP, as in `UnexpectedErrorTests`.
- Permissions are checked in application services against the database, not with `@PreAuthorize` on the token's roles. Someone who is not a member gets a 404.
- Every `@KafkaListener` gets the shared retries and dead-letter topic from `KafkaListenerConfiguration`. Throw `PoisonRecordException` when a retry cannot help. Give each module its own consumer group per topic, and ignore record types it does not know.
- `last_message_at` of a channel and the reply counts of a message are not in their JPA entities. They change with one SQL `update`, because optimistic locking would refuse people who post at the same moment. Repositories in `messaging` flush on save, because rows written over JDBC refer to the new one.
- Tell connected clients something with `LiveEventBroadcaster`, never with `SimpMessagingTemplate`: every live event goes through Redis, also to clients of the same instance. A new event type is a record in `LiveEvent`, and belongs in the table in the Messaging doc.
- Never raise the text buffer of the WebSocket container: Tomcat reserves it for every connection. Long frames arrive in parts (`supportsPartialMessages`), and the size limit of the transport applies to the whole.
- An event to a whole workspace costs a message per colleague. If many people can cause it at once, collect it first, as `LiveFanOut.sendPresence` does.
- After building the app image, recreate the worker too (`docker compose up -d`): `start` keeps the old image, and the worker sends part of the outbox.
- `StompGate` lists the destinations clients may use; add new ones there. It must end a connection itself: what a `ChannelInterceptor` throws is only logged, because we have Spring handle the frames of a client in order.
- `LiveChatTests` runs two instances of the app against one Redis. `StompClient` in the tests shows the frames and close codes a browser would get.
- In SQL for `JdbcClient`, write array slices as `[1\\:20]`: Spring reads `:20` as a parameter.
- The worker has one sub-package per capability below `application/port/{in,out}`, `application/service` and `domain/{model,service}`. Each needs its own `package-info.java` with the jMolecules role.
- An event that arrives late or is replayed may not bring back what was deleted: `SearchIndex.remove` remembers the id, and `upsert` checks it. Keep that when adding a kind of search entry.
- The search query must keep `plan_cache_mode = force_custom_plan`. Without it, searches get many times slower after a few calls on the same connection. `SearchTests` checks the speed.
- `NotifyHandler` records an event as processed last, not in the transaction of its rows: a crash in between must not lose the pushes.
- Pushes show on lock screens: `PushPolicy.title` has no message text, names of people or document titles. The worker calls the endpoints that browsers register, so only hosts in `PUSH_SERVICE_HOSTS` are accepted.
- `POST /actuator/dlt/<topic>/replay` on the worker's management port sends dead letters to their topic again.
- Worker jobs report failures with `WorkerMetrics.measure`. Add a new job name to the list in `MicrometerWorkerMetrics`, or its first failure raises no alert.
- Retention APIs delete objects from storage before the rows that name them, through a callback. The other way round, a crash leaves files that nobody finds again.
- `WorkerInstance` starts a worker next to the app in a test. `WorkerFlowTests` runs both roles with real storage, ClamAV and libvips. Libvips runs in a container from `deploy/images/app-base`, so the tests do not need it on the machine.
- Never scan or serve the object key that a browser can write to: its upload URL still works afterwards. `ConfirmUploadHandler` copies the file to a new key first.
- `namastack.outbox.retry.max-retries` stays at the maximum. Any lower value silently drops events when Kafka is down for longer than the retries last.
- The outbox runs in both roles, because worker jobs can call use cases that publish events. The worker therefore only starts on a migrated database; on a new environment it restarts until the app role has migrated.
- Readiness covers PostgreSQL only. Do not add Redis or Kafka: chat has to stay up without them. The alerts in `deploy/helm/collab-env/files/alerts.yaml` watch them instead.
- Send to a user's `/queue/events` only through `LiveFanOut`: it sends one message per connection. Given one message for all of them, Spring reaches only the first, because we keep the frames of a client in order.
- Sign-in locks the user's row (`findByIdentityForUpdate`): several tabs may sign in at the same moment.
- In `web/`, a feature may import another feature only through its `index.ts` (ESLint).
- `web/src/features/chat/model/realtime.ts` is the only place that turns live events into cache changes. Messages are sent through `Outbox`, never directly on the socket, so that a retry keeps its `clientId`.
- The server does not say when a subscription starts. Whoever listens to a topic in `web/` uses `useTopic` with `useCatchUp`, which fetches again a second later; otherwise an event is sometimes lost.
- The Playwright tests all sign in as `ada` and `grace`, who share the rate limits: a test that sends much must pace itself. They share profile, bell and sessions too: do not rename them, or sign out sessions that a test did not start.
- In a Playwright test, do not call `getNotifications()` while a notification is being shown: Chromium then forgets it. Wait a second first, as in `e2e/more.spec.ts`.
- The Playwright tests need full Chromium (`channel: "chromium"`): the headless shell has no notifications.
- Search, settings and admin are separate bundles, loaded on demand. Import them only with `import()`, because the first load has to stay below 300 KB.
- `web/src/shared/assets` reads files, `web/src/features/assets` uploads and shows them. Look up single users and files only with the hooks there and in `shared/users`: they put many ids in one request.
- Links from pushes come from outside the page: open them only after `isAppPath`.
- In `web/src/features/canvas`, change the document only through `CanvasSession.edit` (one step to undo) or `type` (typing, undone together). They refuse edits of who may only look. Write nodes with the helpers of `packages/canvas-model`, never as raw maps.
- Everything in a canvas document and in awareness comes from other people's browsers. Read nodes through `DocumentView` or `readNode`, and others' presence through `peersOf`.
- Pixi must be imported after `pixi.js/unsafe-eval`, or our Content Security Policy stops it. `features/canvas/index.ts` may not import the editor itself, or the list of canvases loads Pixi too.
- Text on the canvas may only be drawn or measured when `Fonts.isReady` says so: Pixi keeps the first outcome. A new version of a `@fontsource-variable` package can change where lines break in existing canvases.
- `CanvasStage` draws only when something changed. New state that shows on the canvas has to set `#needsDrawing`.
- Before the server does something with the latest version of a canvas (naming, export), call `transport.flush()`. Otherwise it is without the last edits.
- `POST /versions` replaces a name that the newest version has already, and `PUT /grants` replaces the whole list. Look at what is there first, as in `versionQueries.ts` and `sharingQueries.ts`.
- The bell of `ada` and `grace` has notifications of earlier Playwright runs: find one by a text that is unique to the test.
- Playwright's `setOffline` leaves open WebSockets alone. Use `breakable` in `e2e/canvas.spec.ts` to cut a connection.
- After a change in `web/render` or the scene code, run `pnpm --filter @collab/web build` before the tests of `canvas-render`: they open the build. `KEEP=<file>.png` saves a sample picture to look at.
- What the page in `web/render` asks for is answered by `canvas-render/src/site.ts`; it has no network. A new kind of file or request has to be added there.
- `playwright-core` and `@playwright/test` stay on one version, and Chromium in the image follows from it.
- `canvas-render` must answer 422 only for what can never be drawn: the worker does not try those again. Only an unreadable canvas raises an alert.
- Only show files in a thumbnail that belong to the canvas itself. Editors can put the id of any file in a document.
- `canvas` states are up to 20 MB, so they never go through JPA: `JdbcSnapshotRecords` writes them and `StoredState` reads them a piece at a time.
- Every change to a document goes through `DocumentGate.lockFor...` or `findAndLock`. Read the clock after that, because the lock can take a while.
- Canvas sync hears of changes only through `SyncNotifier`, after the commit. Its messages may get lost.
- The projection of a canvas comes from a browser. Only what `ProjectionInspector` returns may be stored or indexed. It uses the schema in `contracts/canvas-projection`, which `packages/canvas-model` tests against too.
- Deleted comments keep their text until retention erases it, because of legal holds. Every query on `canvas.comments` must leave them out.
- `CanvasUpdated` is also sent for a rename, so consumers order by `occurredAt`, not by `snapshotVersion`.
- In `sync/`, end a connection only with `end` in `rooms.ts`. It closes the socket first, or the client sees code 1000 instead of ours.
- In `sync/`, load a document from the log first and the snapshot second. The other way round, an edit that is stored in between is in neither.
- `sync/test/support/canvas.ts` stands in for the app. Change it together with `canvas-internal.yaml`; `contract.test.ts` checks it.
- In `sync/` and `canvas-render/`, `start.ts` and `main.ts` may import nothing that leads to `metrics.ts`, except types. Metrics that are made before the telemetry starts are silently lost.
- Keep CI able to pass on 2 CPUs and 8 GB, the runner of a private repository. To try a change to `ci.yml` before pushing, run its commands in a fresh clone under `taskset -c 0,1`, with nothing else running, or `SearchTests` is slow.
- Actions in `.github/workflows/` are pinned to a commit, with the version behind it. A new version of pnpm, Node or Java comes from the files of the repository, except `java-version`.
- Never use ids of users or documents as metric labels. A new metric belongs in `metrics.ts` and in the doc of the service.
- Telemetry of `web/` goes only through `shared/telemetry`. Do not add instrumentations of OpenTelemetry or messages of errors: they contain texts of users and signed addresses. The same goes for spans of downloads in `canvas-render`.
- A new name or outcome in `measure()` becomes a series in Prometheus, so keep them few.
- Errors thrown from a Hocuspocus hook should be a `Refusal`: Hocuspocus prints every error that has a message.
- A deleted workspace can be restored for `RETENTION_SOFT_DELETE_DAYS` days, so do not remove or change data on `WorkspaceDeleted`; the retention job erases. Both roles need the same value.
- Revoking a session must end the Keycloak session too, or that browser signs in again by itself.

### Errors and transactions

From the Vavr ADR; getting this wrong silently commits bad data:

- Domain objects are created with `validateThenCreate(...)`, which returns `Validation` and collects every error. Use cases that can be refused return `Either<Error, Void>`, or `Either<Error, T>` when they return data; those without expected failures return their value or `void`. `LayerRulesTests` fails when one of the latter calls something that returns `Either` or `Validation`, unless it is listed there with a reason.
- Expected failures are records in the module's sealed hierarchy in `domain.error`. Exceptions are only for bugs and infrastructure failures.
- In the application layer, use `@UseCaseTransaction` (`readOnly = true` for reads) for every transaction, whatever the method returns. Spring's `@Transactional` is never allowed there: it commits on a `Left`.
- `@UseCaseTransaction` must keep `rollbackForWithEither = Object.class`; naming a sealed interface there throws an NPE and leaves the transaction open. Register the library's interceptor in our own configuration, because importing its config class stops Boot from starting.
- Stay on `transactional-either-spring-boot` 1.0.0 while on Java 25.
- A use case called from an `@ApplicationModuleListener` returns `Right` when there is nothing left to do. A `Left` there rolls back the listener and the event is resubmitted.
- `adapter.in` maps errors to problem-details codes with an exhaustive `switch` and no `default`.

## Running and deploying

- **Local:** `compose.yaml` runs the whole stack; `deploy/local/` holds its configuration. A gateway stands in for the ingress. Keycloak is on port 8180 (`admin`/`admin`, users `ada`/`ada` and `grace`/`grace`).
- **Kubernetes:** packaged with Helm under `deploy/helm/`: a chart per deployable (`collab-app` holds both the app and worker deployments) and the `collab-env` umbrella chart per environment. On-prem first, AKS later, with only values changing.
- Images: Jib for the app, multi-stage Dockerfile for sync and canvas-render, nginx-unprivileged for web. The app image also needs `vips` and fonts, so Jib needs a base image that contains them.

What the local setup respects, and changes to it must too:

- Configuration is environment variables only. `app` and `worker` are the only Spring profiles; do not add a `local` or `dev` one.
- Run the image twice, once per `COLLAB_ROLE`. Without the worker or ClamAV, uploads are never scanned and end as `FAILED`.
- The specs configure Redis through Sentinel (`REDIS_SENTINELS`, `REDIS_MASTER`) and define no single-node setting.
- Presigned URLs must use a hostname the browser can reach: set `S3_PUBLIC_ENDPOINT` apart from `S3_ENDPOINT`.
- Object storage is Garage, SeaweedFS or Ceph (not chosen yet). The architecture doc rules out MinIO. The local stack uses SeaweedFS as a stand-in, which is not a decision.
- Never commit a key, also not one for development: the repository is public. `create-secrets.mjs` makes those of the local stack and `TestSecrets` those of the tests.
- The Keycloak dev realm is in `deploy/keycloak/`.
- Telemetry is only exported when `COLLAB_OTLP_ENABLED` is `true`, to `OTEL_EXPORTER_OTLP_ENDPOINT`.
- Take image versions from `docs/platform/versions.md`. It tracks Debian 13 for Node images, where the sync doc still says `node:24-slim`.
