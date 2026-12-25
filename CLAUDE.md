# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Status

This repo will hold the whole Collab app (Slack-style chat plus a Figma-style shared canvas), built from the specs in `docs/`. As of 2026-12-25 it contains only docs: no build files, no code, no containers. Update this file as each part is scaffolded, above all **Commands**.

## Which doc to read

Read the shared contracts doc first, then the doc of the component you are working on.

| Doc in `docs/` | Use it for |
| --- | --- |
| `Collab app – shared contracts and conventions.md` | Repo layout, layer rules, API conventions, tokens, roles, Kafka topics, Avro schemas, Redis keys, data conventions, common env vars |
| `Collab app – {Auth,Messaging,Canvas,Assets,Worker} module.md` | Each Spring module: API, domain model, endpoints, tables, flows, config, required tests |
| `Collab app – Canvas sync service.md` | The Node service, its protocol and close codes, and the Yjs document schema |
| `Collab app – Web frontend.md` | The React app |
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
- The specs cite RFC-0001 (canvas co-editing), which is not in this repo.
- `docs/summary.md` is a snapshot of the folder from 2026-12-22, not an index.
- `<company>` in package names is `schippernaasttilde`, so the Java root package is `com.schippernaasttilde.collab`. In hostnames (`collab.<company>`) it is still a placeholder: the domain is not decided.

## Commands

None of these work yet. They follow from the chosen tools (Gradle Kotlin DSL, pnpm workspace, Vitest, Helm); correct them when the builds exist.

```bash
# JVM: app/, contracts/
./gradlew build                                   # compile, Spotless check, all tests
./gradlew :app:test --tests '*ModularityTests'    # one test class; add .methodName for one test
./gradlew spotlessApply
./gradlew :app:jibDockerBuild                     # app image into the local Docker daemon

# Node: sync/, web/, packages/
pnpm install
pnpm --filter web build
pnpm --filter sync exec vitest run <file> -t '<test name>'

# Helm
helm lint deploy/helm/<chart>
helm template deploy/helm/<chart>
```

JVM and sync integration tests use Testcontainers, so they need a running Docker daemon.

## Architecture

Three deployables from one monorepo (target layout is in the shared contracts doc):

- **`app/`**: one Spring Modulith application with modules `auth`, `messaging`, `canvas`, `assets`, `worker` and a `shared` kernel. One image runs in two roles, set by `COLLAB_ROLE`: `app` (REST, STOMP, event publication, Flyway migrations) and `worker` (Kafka consumers and scheduled jobs, no HTTP except actuator).
- **`sync/`**: Node service that relays Yjs updates. It holds no business rules: it asks the Canvas module for access over `/internal/*` and hands snapshots back to it.
- **`web/`**: React single-page app. It shares the Yjs schema with `sync/` through `packages/canvas-model`.

A fourth, `canvas-render` (Playwright, thumbnails and exports), is proposed but not approved.

### How data moves

- PostgreSQL is the system of record, with one schema per module and no foreign keys across schemas.
- **Redis carries what may be lost** (live fan-out, presence, caches). **Kafka carries what may not** (indexing, notifications, scans, exports). Every flow saves first, then delivers. Exception: the per-document Redis stream is the durability point for canvas edits, so sync must append an update there before applying or relaying it.
- Integration events are published inside the saving transaction through Spring Modulith's event registry and reach Kafka after commit. Delivery is at least once, so consumers must be idempotent.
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
- REST is OpenAPI-first: edit `contracts/openapi/<module>.yaml`, then implement the generated interface.

### Errors and transactions

From the Vavr ADR; getting this wrong silently commits bad data:

- Domain objects are created with `validateThenCreate(...)`, which returns `Validation` and collects every error. Use cases return `Either<Error, Void>`, or `Either<Error, T>` when they return data.
- Expected failures are records in the module's sealed hierarchy in `domain.error`. Exceptions are only for bugs and infrastructure failures.
- Annotate use cases that write and return `Either` with `@UseCaseTransaction`, never Spring's `@Transactional`, which commits on a `Left`.
- `@UseCaseTransaction` must keep `rollbackForWithEither = Object.class`; naming a sealed interface there throws an NPE and leaves the transaction open. Register the library's interceptor in our own configuration, because importing its config class stops Boot from starting.
- Stay on `transactional-either-spring-boot` 1.0.0 while on Java 25.
- A use case called from an `@ApplicationModuleListener` returns `Right` when there is nothing left to do. A `Left` there rolls back the listener and the event is resubmitted.
- `adapter.in` maps errors to problem-details codes with an exhaustive `switch` and no `default`.

## Running and deploying

- **Local:** the stack runs in Docker. The specs do not describe this setup yet.
- **Kubernetes:** packaged with Helm under `deploy/helm/`: a chart per deployable (`collab-app` holds both the app and worker deployments) and the `collab-env` umbrella chart per environment. On-prem first, AKS later, with only values changing.
- Images: Jib for the app, multi-stage Dockerfile for sync, nginx-unprivileged for web. The app image also needs `vips` and fonts, so Jib needs a base image that contains them.

What the local setup has to respect:

- Configuration is environment variables only. `app` and `worker` are the only Spring profiles; do not add a `local` or `dev` one.
- Run the image twice, once per `COLLAB_ROLE`. Without the worker, uploads are never scanned and time out as `FAILED`.
- The specs configure Redis through Sentinel (`REDIS_SENTINELS`, `REDIS_MASTER`) and define no single-node setting.
- Presigned URLs must use a hostname the browser can reach: set `S3_PUBLIC_ENDPOINT` apart from `S3_ENDPOINT`.
- Object storage is Garage, SeaweedFS or Ceph (not chosen yet). The architecture doc rules out MinIO.
- The Keycloak dev realm belongs in `deploy/keycloak/`.
- Take image versions from `docs/platform/versions.md`. It tracks Debian 13 for Node images, where the sync doc still says `node:24-slim`.
