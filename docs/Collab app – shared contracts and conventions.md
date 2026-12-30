# Collab app – shared contracts and conventions

Dec 21, 2026

## Purpose

This doc holds every contract that more than one component depends on: repo layout, module rules, API conventions, tokens, permissions, Kafka topics, Avro schemas and Redis keys. Component docs reference it and never redefine these; if a component needs a change here, change this doc first.

The system architecture doc (20 Dec 2026) is the source for domains and data flows, with one change decided on 21 Dec 2026: the five Spring Boot services become modules of one Spring Modulith application. Canvas sync stays a separate Node service. Error handling follows [Use Vavr for domain validation and use case results](adr/261223-use-vavr-for-domain-validation-and-use-case-results.md), decided on 23 Dec 2026. Items marked **Proposed – confirm** are defaults chosen to unblock building; treat them as decided until someone changes them.

### Component doc template

Every component doc uses these sections, in this order:

1. **Summary** – what the component does, in two or three sentences.
2. **Responsibilities and non-goals**
3. **Dependencies** – what it calls and what calls it.
4. **Module API** – the types other modules may use.
5. **Domain model and ports** – aggregates and their invariants, domain services, application services (use cases), inbound and outbound ports, and the adapters behind them.
6. **REST and WebSocket API**
7. **Data model** – tables it owns, with columns, keys and indexes.
8. **Events** – what it publishes and consumes.
9. **Security** – authentication and the permission checks it enforces.
10. **Key flows** – step-by-step behaviour for the main use cases.
11. **Configuration** – environment variables and defaults.
12. **Errors and resilience** – timeouts, retries, idempotency, failure modes.
13. **Observability** – metrics, traces, logs, health checks.
14. **Testing** – what must be covered and how.
15. **Build and deploy** – code location, deployment role, scaling.
16. **Open questions**

## Repository and build

One monorepo holds the Spring Modulith application, the canvas sync service, the frontend and the Helm charts. The JVM side is a Gradle multi-module build (Kotlin DSL); the Node side is a pnpm workspace.

```
collab/
  settings.gradle.kts
  gradle/libs.versions.toml          # version catalog: every JVM version in one place
  build-logic/                       # Gradle convention plugins
  app/                               # the Spring Modulith application (one Spring Boot app)
    src/main/java/com/<company>/collab/
      CollabApplication.java
      auth/        messaging/   canvas/   assets/   worker/   # application modules
      shared/                        # shared kernel: ids, time, problem details, security helpers
    src/test/java/.../ModularityTests.java
  contracts/                         # Avro schemas (.avsc), OpenAPI specs, generated Java classes
    recordings/                      # requests of sync to the app, checked by the tests of both
  sync/                              # Node canvas sync service (TypeScript)
  canvas-render/                     # Node service that draws thumbnails and exports (TypeScript)
  load/                              # Load test of chat, against the running stack (TypeScript)
  web/                               # React + TypeScript frontend (Vite)
  packages/
    api-client/                      # TypeScript client generated from contracts/openapi
    canvas-model/                    # shared Yjs document schema, used by web/ and sync/
    node-telemetry/                  # OpenTelemetry for the Node services
  deploy/helm/
    collab-app/                      # one chart, two deployments: app and worker
    collab-sync/   collab-web/   collab-clamav/   canvas-render/
    collab-env/                      # umbrella chart per environment
```

### Module structure: hexagonal inside, Modulith outside

Each top-level package under `com.<company>.collab` is a Spring Modulith application module, and inside each module the code follows a hexagonal (ports and adapters) structure with DDD building blocks. Both are verified on every build.

```
messaging/                         # one module; the same shape for auth, canvas, assets, worker
  ChannelAccess.java               # module API (root package = named interface "api"):
  MessageCreated.java              #   interfaces, DTO records, integration events
  domain/
    model/                         # aggregates, entities, value objects, domain events
    error/                         # the module's sealed error hierarchy
    service/                       # domain services: pure logic spanning aggregates
    factory/                       # make aggregates that need something injected
    repository/                    # one repository port per aggregate
  application/
    port/in/                       # use-case interfaces, commands, queries, results
    port/out/                      # other secondary ports (broadcasting, storage, other modules)
    service/                       # application services implementing port/in
  adapter/
    in/web/                        # REST controllers (implement generated OpenAPI interfaces)
    in/ws/  in/kafka/  in/events/  in/scheduling/
    in/api/                        # implementations of the module API, delegating to port/in
    out/persistence/               # JPA entities, Spring Data repositories, mappers, port impls
    out/redis/  out/s3/  out/kafka/
    out/modules/                   # adapters that call other modules' APIs
  config/                          # Spring wiring for this module
```

### Layer rules

| Layer | May depend on | Must not use |
| --- | --- | --- |
| `domain` | Java, `io.vavr`, jMolecules annotations (`org.jmolecules`), `shared.domain` (ids, `Clock`, base types) | Spring, JPA, Jackson, any adapter or application type |
| `application` | `domain`, `shared`, `io.vavr`, jMolecules annotations (`org.jmolecules`), SLF4J (`org.slf4j`) for logging | Adapters, JPA, web, Redis or Kafka types. Allowed Spring: only `@Service`. Spring’s `@Transactional` is never allowed, whatever the method returns: use `@UseCaseTransaction` from `shared` |
| `adapter.in` | `application.port.in`, `io.vavr`, module API types | `domain`, `application.port.out` or `application.service` |
| `adapter.out` | `application.port.out`, frameworks | `domain`, `application.port.in` or `application.service` |
| Module root (API) | `shared` only; plain records and interfaces | Domain, application or Vavr types in signatures |

**Decided 27 Dec 2026** ([ADR](adr/261227-map-domain-types-in-the-application-layer.md)): the domain is closed to everything but the application layer, and jMolecules enforces it. All four `domain` packages carry `@Application`, so ports and adapters cannot use their types:

- `port/in` has its own failure type (`AssetFailure`). A class in `application/service` maps the domain errors to it, with an exhaustive `switch`, and `adapter.in` maps it to problem-details codes.
- `port/out` works with ids, module API types and records of plain values (`AssetRecord`, saved through `AssetRecords`). The repository interface stays in the domain, and `application/service` implements it (`StoredAssetRepository`).
- The mappers in `application` are written by hand (`AssetRecordMapper`), each with a test that no field is lost or swapped. MapStruct stays in `adapter.out.persistence`: the core does not depend on it.

This holds for every module. jMolecules checks it by the labels of the packages, and `LayerRulesTests` by their names.

### Building blocks

- **Aggregates** are plain Java classes that protect their own invariants. State changes happen only through methods named after the business action (`message.edit(text, editor, now)`), never setters. One that takes unchecked input is created through a static `validateThenCreate(...)` that returns `Validation<Seq<E>, T>`; one made only from valid objects has a factory named after the business action (`Invitation.send`). The constructor is private; `restore(State)` reads a stored one back. A business method that can be refused returns `Either<E, Void>`. Other aggregates are referenced by id. One transaction changes one aggregate where possible; cross-aggregate rules go in domain services or are made eventually consistent through events.
- **Factories.** The factory method stays on the aggregate, with the private constructor and the validation. When making one needs something injected, such as an `IdGenerator`, a `Clock`, or a policy, a class named after the aggregate does that (`MessageFactory`, in `domain/factory`) and calls the factory method. It has no Spring annotation: the `config` class of the module imports it. It never sees a port. What it needs from outside is an interface of the domain that `application/service` implements, as with repositories (`TokenCipher`). It only makes objects: rules stay in the aggregate, and loading, saving and permissions in the handler. An aggregate whose id is not generated (`Membership`) needs none.
- **Value objects** are records. One that can be invalid is created through `validateThenCreate(...)` (`ChannelName`, `EmailAddress`, `FileSize`); an id or a value we make ourselves does not need it. A record’s constructor cannot be hidden, so it keeps a guard that throws: reaching it with invalid data is a bug. The guard leaves out what depends on configuration, because it also runs when a stored row is read.
- **Commands** are records in the use-case interface in `port/in`, named after what they ask (`SendMessage`). Everything that changes something takes one, and has a use case of its own: `SendMessageUseCase` has one method, `handle(SendMessage)`, and `SendMessageHandler` implements it. What handlers share goes into a class of `application/service` (`MessageTexts`). A command with raw input is made through `validateThenCreate(...)`, which returns `Validation<Seq<InvalidField>, T>`, and its constructor throws, as with value objects. It only checks the shape: present, not blank, no missing ids, with `Input` from `shared.usecase`. Repeated ids are taken out, not refused. Limits, allowed characters and everything that depends on configuration or stored data stay in the domain, which also gets data that no command has checked. `adapter.in` makes the command, and calls the use case only when it is valid. A command with a token or another secret leaves it out of its `toString`. A command made from an event that misses something is a `PoisonRecordException`. Queries, jobs, and what only changes a cache or presence take no command.
- **Handlers do not validate.** They pass on what the command or the domain refuses.
- **Domain services** hold rules that do not belong to one aggregate (`OwnershipPolicy`, `MentionParser`). They are pure: no ports, no I/O.
- **Domain events** are records in `domain.model` collected by the aggregate (`registerEvent(...)`, drained by the application service). They are internal to the module.
- **Application services** implement one use case from `port/in`, an interface with `@UseCase`, and are named after it: `QueryChatHandler` implements `QueryChat`. They load aggregates through repository ports, call domain methods and services, save, then publish. A use case that can be refused returns `Either<E, Void>`, or `Either<E, T>` when the caller needs data back. One without expected failures (a question, a reaction to an event, a scheduled job) returns its value or `void`. They own transactions and authorisation checks.
- **Integration events** (the records in the module root, listed in the Kafka section) are made by the application service from domain events and published through the `IntegrationEventPublisher` port. Its adapter calls Spring’s `ApplicationEventPublisher` inside the transaction, so Spring Modulith’s registry (for module listeners) and the outbox (for Kafka) both record the event with the change.
- **Reads:** list and search screens use query ports in `port/out` (for example `ChannelQueries`) that return DTOs straight from SQL, instead of loading aggregates (light CQRS).
- **Persistence:** JPA entities live only in `adapter.out.persistence`, mapped with MapStruct: to and from the stored records of `port/out` (see “Layer rules”). Aggregates keep a `version` that the mapper copies to the entity for optimistic locking. **Decided 21 Dec 2026:** the domain stays framework-free, at the cost of a second class per aggregate.
- **Calls between modules:** a module never imports another module’s API directly in its application layer. It defines an outbound port (for example `WorkspaceMembership` in messaging) and an adapter in `adapter.out.modules` that calls the other module’s API. Events from other modules arrive in `adapter.in.events` (`@ApplicationModuleListener`) and become commands on `port/in`.

### Errors and transactions

- **Expected failures are values.** Each module defines its errors as a sealed interface hierarchy of records in `domain.error`. Java requires all permitted types of a sealed interface to be in the same package here, because the app does not use Java modules, so there is one hierarchy per module and no sealed root in `shared`.
- **Exceptions are for bugs and infrastructure failures** (database down, optimistic lock conflicts). They are not turned into `Left`.
- **A `Left` rolls the transaction back.** Every transaction in the application layer uses `@UseCaseTransaction` from `shared`, also on methods that do not return `Either`; those commit unless they throw. Use `@UseCaseTransaction(readOnly = true)` for reads. Spring’s `@Transactional` is not allowed there, because it commits when a method returns `Left`.
- The application layer maps each error to a failure of `port/in`, and `adapter.in` maps that to a problem-details `code`, both with an exhaustive `switch` (no `default`), so a new error does not compile until it is mapped.
- **A `Left` never carries work that must be kept.** When a use case stores something and also has bad news (a snapshot over the soft limit, an infected file), that is a `Right` whose value says so.
- **Kafka listeners** log a `Left` and acknowledge the record, because a retry gives the same answer. Only exceptions are retried and reach the dead-letter topic. A module doc may send a specific `Left` to the dead-letter topic instead.
- **Module event listeners** (`@ApplicationModuleListener`) already run in a Spring transaction. A `Left` from the use case they call marks that transaction too, so it ends in an `UnexpectedRollbackException` and the event is resubmitted. Use cases called this way therefore return `Right` when there is nothing left to do.
- **Batches** handle each item in its own transaction, so one `Left` does not undo the others.

```java
public sealed interface MessagingError {
    sealed interface ChannelError extends MessagingError {
        record NameTaken(ChannelName name) implements ChannelError {}
        record Archived(ChannelId id) implements ChannelError {}
    }
}

// shared: Transactional is com.emedina.sharedkernel.transactional.Transactional
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Transactional(rollbackForWithEither = Object.class)
public @interface UseCaseTransaction {
    @AliasFor(annotation = Transactional.class, attribute = "readOnly")
    boolean readOnly() default false;
}
```

`@UseCaseTransaction` relies on `transactional-either-spring-boot`. Keep `Object.class` as the rule and register the interceptor in our own configuration; the ADR explains why.

### Verification

- ArchUnit rules check that the constructors of aggregates are private, that each aggregate has a `validateThenCreate` or is listed in `LayerRulesTests` with its other factory, and that a value object with a `validateThenCreate` also throws in its constructor.
- ArchUnit rules fail the build when the application layer uses Spring’s `@Transactional`, and when a method that returns `Either` carries it in any layer. One integration test proves that a `Left` returned after a write leaves no row behind.
- An ArchUnit rule checks that only `<Aggregate>Factory` in `domain/factory` calls the factory methods of an aggregate, apart from `restore`. `LayerRulesTests` lists the aggregates that need no factory.
- ArchUnit rules check, for the modules listed in `LayerRulesTests`, that a use case that changes something handles exactly the one command it is named after, that a command with raw input validates itself and is made nowhere else, and that handlers make no errors about invalid input.
- ArchUnit rules check that every interface in `port/in` has `@UseCase` (except the failure types), and that the class that implements it has its name with `Handler` behind it, instead of `UseCase` if it ends in that.
- ArchUnit rules also check that refusals show in the signature: a failure type of `port/in` is only returned inside an `Either`, use cases declare no exceptions, and a use case that does not return `Either` does not call anything of ours that returns `Either` or `Validation`. Where ignoring that answer is right, `LayerRulesTests` lists the use case with the reason.

- Mark code with jMolecules annotations: `@AggregateRoot`, `@ValueObject`, `@DomainEvent`, `@Repository` (jmolecules-ddd) and `@PrimaryPort`, `@SecondaryPort`, `@PrimaryAdapter`, `@SecondaryAdapter` (jmolecules-hexagonal-architecture), set at package level in `package-info.java` where possible.
- `ModularityTests` runs `ApplicationModules.of(CollabApplication.class).verify()` (module boundaries and cycles) plus ArchUnit with `JMoleculesDddRules.all()`, `JMoleculesArchitectureRules.ensureHexagonal()` and the layer table above as explicit rules.
- Allowed module dependencies are declared with `@ApplicationModule(allowedDependencies = ...)` in each module’s `package-info.java`. `shared` may be used by all; no module may depend on `worker`.
- Each module owns one PostgreSQL schema and keeps its Flyway migrations in `db/migration/<module>/`.

### Tests by layer

| Layer | Test style |
| --- | --- |
| Domain | Plain JUnit, no Spring, no mocks needed |
| Application | JUnit with in-memory fakes of every port (kept in `src/testFixtures`) |
| Adapters | Spring slices (`@WebMvcTest`, `@DataJpaTest`) with Testcontainers |
| Module | `@ApplicationModuleTest` with Testcontainers; other modules’ ports faked |

### Deployments

The same image runs in two roles, chosen by the `COLLAB_ROLE` environment variable (mapped to a Spring profile):

| Role | What runs | Scales on |
| --- | --- | --- |
| `app` | REST APIs, STOMP WebSockets, event publication and externalization. Kafka consumers only for `collab.jobs-results.v1`. | Open WebSocket connections and CPU |
| `worker` | Kafka consumers for search indexing, notifications, thumbnails, exports, virus scanning and retention. No HTTP except actuator. | Kafka consumer lag |

The `worker` module’s consumers are only created when the role is `worker` (`@Profile("worker")`); its job code still obeys the module rules.

### Versions and tooling

| Item | Choice |
| --- | --- |
| Java | 25 (LTS) |
| Spring Boot | 4.x, latest patch at project start, pinned in the version catalog |
| Spring Modulith | 2.x matching the Boot version (2.0 is the first line on Boot 4) |
| Build | Gradle, Kotlin DSL |
| Node | 24 LTS, TypeScript strict mode, pnpm workspaces |
| Images | Jib for the app; multi-stage Dockerfile for sync; tagged with the git SHA |
| Schema migrations | Flyway, per-module folders, run on startup by the `app` role only |
| Code style | Spotless + google-java-format; ESLint + Prettier |
| Functional types | Vavr (`io.vavr:vavr`) 1.1.0 |
| Rollback on `Left` | `io.github.emedina:transactional-either-spring-boot` 1.0.0 (1.1.0 is built for Java 27) |
| Architecture libraries | jMolecules (ddd, hexagonal-architecture, archunit integration), ArchUnit, MapStruct for entity mapping |

The `contracts` build generates Java classes from Avro with the Gradle Avro plugin and server interfaces from OpenAPI with `openapi-generator` (Spring generator, `interfaceOnly=true`). Controllers implement the generated interfaces so the spec and the code cannot drift.

## API conventions

All synchronous APIs are REST/JSON over HTTPS, specified OpenAPI-first in `contracts/openapi/<module>.yaml`, and served by the `app` deployment. The ingress routes on path prefix; there is no API gateway.

| Prefix | Served by | Module |
| --- | --- | --- |
| `/api/v1/auth`, `/api/v1/users`, `/api/v1/workspaces` | app | Auth |
| `/api/v1/channels`, `/api/v1/messages`, `/ws/chat` | app | Messaging |
| `/api/v1/documents` | app | Canvas |
| `/api/v1/assets` | app | Assets |
| `/api/v1/search`, `/api/v1/notifications` | app | Worker (read side, see the Worker doc) |
| `/ws/canvas` | sync | Canvas sync |
| `/internal/*` | app | Called only by canvas sync; blocked at the ingress |

**Rules every endpoint follows**

- **IDs:** UUIDv7, generated by the service that owns the entity, serialised as lowercase strings. Clients may supply a `clientId` (UUID) on create calls for idempotent retries.
- **Naming:** plural nouns, kebab-case paths, camelCase JSON fields. Timestamps are ISO-8601 UTC with milliseconds (`2026-12-21T17:45:03.120Z`).
- **Versioning:** the major version is in the path. Additive changes (new optional fields, new endpoints) need no new version; clients ignore unknown fields.
- **Pagination:** cursor-based. Requests take `limit` (default 50, max 200) and `cursor`; responses return `{ "items": [...], "nextCursor": "..." | null }`. Cursors are opaque base64url strings.
- **Errors:** RFC 9457 problem details (`application/problem+json`) with `type`, `title`, `status`, `detail`, `instance` and a `code` extension such as `CHANNEL_NOT_FOUND`. Spring’s `ProblemDetail` produces this. Each expected error maps to one `code`; a failed `Validation` lists every error in one 400 response. An error nobody expected is always a 500 with code `INTERNAL_SERVER_ERROR` and no cause, never a 401 or 403: canvas sync tries again only after a 5xx, and browsers sign out when a refresh answers 401 or 403.
- **Status codes:** 400 validation, 401 missing or invalid token, 403 permission denied, 404 not found or not visible to the caller, 409 conflict or duplicate `clientId`, 413 payload too large, 429 rate limited, 5xx server errors.
- **Rate limits:** per user, enforced in the app with Bucket4j backed by Redis. Default 20 requests/s with a burst of 40, for all calls under `/api` of a signed-in user together, over all tabs and instances (`API_REQUEST_RATE`, `API_REQUEST_BURST`). Message sends 5/s per user, also over the WebSocket, whose other frames do not count. Any call can answer 429 `RATE_LIMITED` with `Retry-After`, so the OpenAPI specs only mention it for actions with a limit of their own. Signing in and `/internal` are not limited here. Without Redis nothing is limited: after a failure the app leaves it alone for 5 s, so that requests do not wait for it.
- **Headers:** `Authorization: Bearer <access token>` on every call; `traceparent` propagated (W3C Trace Context); `X-Request-Id` echoed back.
- **CORS:** only the web app origin, configured per environment.

## Authentication and permissions

Users sign in through Keycloak (OIDC); the Auth module then issues the app’s own short-lived JWTs. The app and canvas sync validate them locally against Auth’s public keys.

### Tokens

| Token | Format | Lifetime | Where it lives |
| --- | --- | --- | --- |
| Access token | JWT, ES256, `kid` header | 10 min | Browser memory only; sent as `Authorization: Bearer` |
| Refresh token | Opaque, 256-bit random | 30 days sliding, rotated on every use | `HttpOnly; Secure; SameSite=Strict` cookie scoped to `/api/v1/auth` |
| Service token | JWT, ES256 | 5 min, fetched with client credentials | Service memory |

Access token claims:

```json
{
  "iss": "https://collab.<company>/api/v1/auth",
  "aud": "collab",
  "sub": "<userId>",
  "sid": "<sessionId>",
  "name": "Ada Lovelace",
  "ws": { "<workspaceId>": "member", "<workspaceId>": "admin" },
  "iat": 1766335503, "exp": 1766336103
}
```

Canvas sync is the only caller that needs a service token. It gets one with the client-credentials grant from `/api/v1/auth/token` and receives `sub = "svc:canvas-sync"` and `scope = "internal"`. `/internal/*` endpoints accept only that token. Modules inside the app never use tokens to call each other; they call module APIs in process.

Auth publishes its keys at `/api/v1/auth/.well-known/jwks.json`. The app configures Spring Security’s OAuth2 resource server against its own signing keys (no HTTP round trip); canvas sync uses `jose` against the JWKS URL and caches keys for 10 minutes. Keys rotate every 30 days, with the old key kept for 24 hours.

WebSocket connections authenticate once at connect time: STOMP `CONNECT` carries the `Authorization` header, and the canvas sync socket sends the token in its first message. Tokens are never put in URLs. When a token expires, the client refreshes it and sends a re-auth frame; the server closes connections whose token expired more than 60 seconds ago.

### Who owns which permissions

- **Auth** owns users, workspaces, workspace membership and workspace roles. Workspace roles travel in the token.
- **Messaging** owns channel membership.
- **Canvas** owns document sharing.
- **Assets** inherits access from the channel or document an asset is attached to, by calling the owning module’s API (ChannelAccess or DocumentAccess).

### Roles

| Action | Owner | Admin | Member | Guest |
| --- | --- | --- | --- | --- |
| Delete workspace, transfer ownership | Yes | No | No | No |
| Invite or remove members, change roles | Yes | Yes | No | No |
| Create public channel | Yes | Yes | Yes | No |
| Create private channel or DM | Yes | Yes | Yes | DM only |
| See and join public channels | Yes | Yes | Yes | No (invited channels only) |
| Create canvas documents | Yes | Yes | Yes | No |
| Read any message or document in the workspace (compliance export) | Yes | No | No | No |

Channels are `public` (any member can read and join) or `private` (members only). Channel roles: `owner` (renames, archives, manages members) and `member`.

Document roles: `owner` (deletes, transfers ownership), `editor` (edits content, and shares unless they are a guest), `viewer` (reads, comments). A document is private to its owner unless shared with users, a channel, or the whole workspace with a chosen role.

### Revocation

When a membership or role changes, Auth publishes on the Redis channel `auth:access-changed` and emits a `workspaces` event. App instances drop cached permission checks for that user, and Messaging and canvas sync re-check open connections within 5 seconds. The short access-token lifetime bounds anything an instance misses.

A deleted workspace gives nobody access. An owner can restore it for 30 days (decided 26 Dec 2026); see the Auth doc. Until the Worker erases it, modules keep its data as it was.

## Kafka topics and events

Kafka carries events from the app’s modules to the Worker deployment, durably and with replay. Inside the app, modules talk through Spring application events; only events listed here leave the JVM.

### Publishing (outbox)

Modules publish events with `ApplicationEventPublisher` inside the same transaction that saves the data. Spring Modulith’s externalization runs in `outbox` mode on [Namastack Outbox](https://outbox.namastack.io/) (decided 25 Dec 2026): the event is stored in `modulith.outbox_record` in that same transaction and sent to Kafka after commit, in order per key. Events for `@ApplicationModuleListener`s in other modules go through Modulith’s own event publication registry (JDBC, also in the `modulith` schema). Events to externalize are annotated `@Externalized("<topic>::#{<key expression>}")` and implement `shared.domain.IntegrationEvent`: they carry their own `eventId` and `occurredAt`, set once when the event is created. Each module registers an `AvroMapping` bean per event, which runs on every send attempt.

- Producer: `acks=all`, idempotence on, compression `zstd`.
- The outbox never gives up on an event: it retries with a backoff of up to 1 minute for as long as Kafka or the schema registry is down. Namastack’s default is 3 retries, after which the event would never be sent. An event that can never be sent therefore holds up later events with the same key, so alert on the outbox backlog.
- The outbox runs in both roles, which share the work, because worker jobs can call use cases that publish events.
- Failed module listener publications are resubmitted on a schedule (every 60 s) by one instance, never on restart (`republish-outstanding-events-on-restart=false`).
- Completed outbox records and publications are deleted after 7 days.

### Topics

| Topic | Key | Partitions | Producer module | Consumers |
| --- | --- | --- | --- | --- |
| `collab.messages.v1` | `channelId` | 12 | Messaging | Worker (search, notifications) |
| `collab.canvas.v1` | `documentId` | 12 | Canvas | Worker (search, thumbnails, exports) |
| `collab.assets.v1` | `assetId` | 6 | Assets | Worker (scan, thumbnails, search) |
| `collab.workspaces.v1` | `workspaceId` | 3 | Auth | Worker (search clean-up) |
| `collab.notifications.v1` | `userId` | 6 | Worker | Worker (push delivery) |
| `collab.jobs-results.v1` | `ownerId` | 6 | Worker | App (Assets and Canvas update status) |

All topics: replication factor 3, `min.insync.replicas=2`, retention 14 days. Each has a dead-letter topic `<topic>.dlt` with retention 30 days.

### Schemas

Event values are Avro, registered in Apicurio Registry (Confluent-compatible API) under `TopicRecordNameStrategy`, so one topic can carry several record types. Schemas live in `libs/contracts/avro/`, namespace `com.<company>.collab.events`. Compatibility mode: `BACKWARD` (consumers upgrade first; add fields only with defaults).

Every record starts with a common `header` field:

```json
{ "type": "record", "name": "EventHeader", "fields": [
  { "name": "eventId", "type": { "type": "string", "logicalType": "uuid" } },
  { "name": "occurredAt", "type": { "type": "long", "logicalType": "timestamp-millis" } },
  { "name": "workspaceId", "type": { "type": "string", "logicalType": "uuid" } },
  { "name": "actorId", "type": ["null", "string"], "default": null }
]}
```

The `traceparent` travels as a Kafka header, not in the record.

| Topic | Record | Fields after `header` |
| --- | --- | --- |
| messages | `MessageCreated` | `messageId`, `channelId`, `threadRootId?`, `authorId`, `text`, `mentionedUserIds[]`, `notifyUserIds[]`, `assetIds[]` |
| messages | `MessageEdited` | `messageId`, `channelId`, `text`, `mentionedUserIds[]` |
| messages | `MessageDeleted` | `messageId`, `channelId` |
| messages | `ChannelChanged` | `channelId`, `name`, `visibility`, `archived` |
| canvas | `CanvasUpdated` | `documentId`, `title`, `snapshotVersion`, `plainText` (max 100 KB, for search), `editorIds[]` |
| canvas | `DocumentDeleted` | `documentId` |
| canvas | `CommentCreated` | `documentId`, `title`, `threadId`, `commentId`, `authorId`, `text`, `mentionedUserIds[]`, `notifyUserIds[]` |
| canvas | `ExportRequested` | `exportId`, `documentId`, `snapshotVersion`, `format` (`png, pdf`), `pageId?`, `scale`, `requestedBy` |
| assets | `AssetUploaded` | `assetId`, `ownerType` (`CHANNEL`, `DOCUMENT`, `USER`), `ownerId`, `objectKey`, `fileName`, `contentType`, `sizeBytes` |
| assets | `AssetDeleted` | `assetId`, `objectKey` |
| workspaces | `MemberAdded`, `MemberRemoved`, `RoleChanged` | `userId`, `role?` |
| workspaces | `WorkspaceDeleted` | (header only) |
| notifications | `NotificationRequested` | `notificationId`, `userId`, `kind` (`MENTION`, `DM`, `THREAD_REPLY`, `DOC_SHARED`), `containerId` (channel or document), `title`, `body`, `link`, `sourceEventId`. The title and body are those of the push, so without message text |
| jobs-results | `AssetProcessed` | `assetId`, `scanStatus` (`CLEAN`, `INFECTED`, `FAILED`), `thumbnailKeys[]`, width?, height?, sha256, detectedContentType |
| jobs-results | `ExportCompleted` | `exportId`, `documentId`, `status`, `objectKey?`, `error?` |
| jobs-results | `ThumbnailCreated` | `documentId`, `snapshotVersion`, `objectKey` |
| canvas | DocumentShared | documentId, title, sharedBy, newUserIds\[\], role |

Messaging fills `notifyUserIds` (mentioned users, DM members, thread participants), so the Worker never needs to read channel membership.

### Consuming

- Spring Kafka with `DefaultErrorHandler`: 3 retries with backoff of 1 s, 5 s and 30 s, then `DeadLetterPublishingRecoverer` to `<topic>.dlt`. Validation and deserialization errors go straight to the DLT.
- Delivery is at least once. Consumers are idempotent: each consumer group records `eventId` in a `processed_events` table (deleted after 14 days) in the same transaction as its side effect, or makes the side effect idempotent by key.
- Consumer group ids: `collab-worker-<purpose>` (for example `collab-worker-search`) and `collab-app-jobs-results-<module>`. Assets and Canvas each have their own group, because in one shared group each would only see part of the records. A listener ignores record types it does not know.

## Redis keys and channels

Redis carries what must arrive now and what can be lost on restart: live fan-out, presence, sessions, rate limits and short-lived caches. Nothing in Redis is the only copy of user data.

Deployment: one primary with two replicas behind Sentinel, AOF persistence on (sessions survive a restart). All keys are prefixed `collab:`; the table omits the prefix.

| Key or channel | Type | TTL | Owner | Purpose |
| --- | --- | --- | --- | --- |
| `chat:channel:{channelId}` | pub/sub | – | Messaging | New, edited and deleted messages, reactions, typing. Each app instance subscribes for channels its connected users belong to. |
| `chat:user:{userId}` | pub/sub | – | Messaging | Events for one user: new DM, unread counts, membership changes, forced disconnect. |
| `presence:user:{userId}` | string (`online` / `away`) | 60 s | Messaging | Refreshed by client heartbeat every 25 s. Missing key = offline. |
| `presence:ws:{workspaceId}` | sorted set (userId → last seen ms) | none; pruned every minute | Messaging | Online list for a workspace. |
| `presence:workspaces` | set of `workspaceId` | none | Messaging | Which `presence:ws:*` keys the pruning job has to look at. |
| `presence:events:{workspaceId}` | pub/sub | – | Messaging | Presence changes, fanned out to clients. |
| `auth:session:{sessionId}` | hash (`userId`, `createdAt`, `lastUsedAt`, `userAgent` and more, see the Auth doc) | 30 days, extended on refresh | Auth | Session record. |
| `auth:login:{state}` | string (JSON) | 10 min | Auth | A sign-in that is under way at Keycloak. Read once. |
| `auth:user-sessions:{userId}` | set of `sessionId` | 30 days, extended on refresh | Auth | The sessions of one user. |
| `auth:idp-sessions:{sid}` | set of `sessionId` | 30 days, extended on refresh | Auth | The sessions that belong to one Keycloak session, for back-channel logout. |
| `auth:active-sessions` | sorted set (`sessionId` → expiry in ms) | none; pruned every 5 min | Auth | Counts the active sessions. |
| `auth:refresh:{sha256(token)}` | string → `sessionId` | 30 days | Auth | Refresh token lookup. Stays after rotation until its TTL ends, so that a reused token still leads to the session it has to revoke. |
| `auth:access-changed` | pub/sub | – | Auth | `{userId, workspaceId}` when membership or role changes. `userId` is null when the workspace was deleted: then it is about everyone. |
| `perm:{module}:{userId}:{resourceId}` | string | 60 s | Messaging, Canvas | Cached permission check results. Messaging keeps the readable channel ids per workspace here, for search. |
| `ratelimit:{bucket}:{userId}` | Bucket4j state | per bucket | app | Rate limiting. |
| `canvas-thumbnails:due` | sorted set (`{workspaceId}:{documentId}` → when it is due, ms) | none | Worker | Canvases that need a new thumbnail. |
| `canvas-thumbnails:started:{workspaceId}:{documentId}` | string | 60 s | Worker | At most one thumbnail per minute. |
| `canvas-thumbnails:failures:{workspaceId}:{documentId}` | counter | 1 h | Worker | When to stop trying. |
| `canvas:*` | see the Canvas sync service doc | – | Canvas sync | Update streams, fan-out channels, editor counts, and the control channels canvas:permissions-changed, canvas:document-events and canvas:collab-flag-changed. Defined in the Canvas sync service and Canvas module docs. |

Payloads on pub/sub channels are JSON envelopes: `{ "type": "message.created", "id": "<uuid>", "ts": "<iso>", "data": { ... } }`. Clients receive the same envelope over STOMP, so `type` names are part of the client contract and listed in the Messaging doc.

## Data conventions

One PostgreSQL 17 cluster (CloudNativePG), one database `collab`, one schema per module: `auth`, `messaging`, `canvas`, `assets`, `worker`, plus `modulith` for the outbox and the event publication registry. The app connects with one role; module boundaries are enforced by `ModularityTests` and code review, not database grants.

- **Tables:** snake\_case, plural (`channel_members`). Every table has `id uuid primary key` (UUIDv7), `created_at timestamptz not null default now()`, `updated_at timestamptz not null`.
- **Tenancy:** every workspace-scoped table has `workspace_id uuid not null`, and it leads every index used by list queries.
- **Concurrency:** mutable rows have `version bigint not null` for JPA optimistic locking.
- **Soft delete:** user-visible content (messages, documents, assets) has `deleted_at timestamptz`; hard deletion happens in Worker retention jobs.
- **Cross-module references:** store the other module’s id as a plain `uuid` column, no foreign key across schemas.
- **Access:** Spring Data JPA for aggregates; jOOQ or `JdbcClient` allowed for read-heavy queries inside a module.
- **Migrations:** `db/migration/<module>/V<yyyyMMddHHmm>__<description>.sql`; only forward migrations; every change must work with the previous app version running (expand, then contract).

Object storage (S3 API) uses four buckets, all private, accessed through presigned URLs only:

| Bucket | Object key | Contents |
| --- | --- | --- |
| `collab-uploads` | `{workspaceId}/{assetId}/upload`, then `{workspaceId}/{assetId}/{random id}` | Uploaded files: where the browser writes, and the copy that is scanned and served |
| `collab-thumbnails` | `{workspaceId}/{assetId or documentId}/{size}.webp` | Sizes `256`, `1024` |
| `collab-exports` | `{workspaceId}/{exportId}.{png,svg,pdf}` | Canvas exports. The app deletes them after 7 days |
| `collab-snapshots` | `{workspaceId}/{documentId}/{snapshotVersion}.bin` | Not used: snapshots stay in PostgreSQL bytea (RFC-0001) |

## Observability

- **Traces and metrics:** OpenTelemetry. The app uses the OpenTelemetry Spring Boot starter; canvas sync and canvas-render use the Node SDK through `packages/node-telemetry`, and the web app has its own part (see its doc). All export OTLP to an OpenTelemetry Collector on the cluster. Spring Modulith’s observability module adds a span per module call.
- **Logs:** JSON to stdout, one line per event, with `traceId`, `spanId`, `userId`, `workspaceId`, `module`. Never log message text, canvas content, tokens or file names.
- **Health:** `/actuator/health/liveness` and `/actuator/health/readiness` on the management port. For the app image, readiness includes PostgreSQL only: without Redis or Kafka chat keeps working in a reduced form (see the Messaging doc), and taking every instance out of service would turn that into a full outage. Alert on Redis and Kafka instead. Canvas sync has its own readiness rules.
- **Ports:** 8080 for traffic, 8081 for management (not exposed by the ingress).
- **Dependency metrics:** every app instance reports `collab.dependency.up{dependency}` (1 or 0, for `redis` and `kafka`), `collab.outbox.unsent.records` and `collab.outbox.oldest.unsent` (seconds). The alerts on them are in `deploy/helm/collab-env/files/alerts.yaml`.
- **Required metrics:** HTTP latency by route, open WebSocket connections, STOMP messages in and out, outbox backlog (unsent outbox records), Kafka consumer lag per group, DLT message count.

## Configuration

Configuration comes from environment variables, set by Helm values, ConfigMaps and Secrets. No per-environment Spring profiles; the only profiles are the roles `app` and `worker`.

| Variable | Example | Used by |
| --- | --- | --- |
| `COLLAB_ROLE` | `app` / `worker` | app image |
| `COLLAB_PUBLIC_URL` | `https://collab.<company>` | app, sync |
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | `jdbc:postgresql://collab-pg-rw:5432/collab` | app |
| `REDIS_SENTINELS`, `REDIS_MASTER`, `REDIS_PASSWORD` | `collab-redis-sentinel:26379` | app, sync |
| `KAFKA_BOOTSTRAP` | `collab-kafka-bootstrap:9092` | app |
| `SCHEMA_REGISTRY_URL` | `http://apicurio:8080/apis/ccompat/v7` | app |
| `S3_PUBLIC_ENDPOINT` | the storage hostname that browsers reach; defaults to `S3_ENDPOINT` | app |
| `S3_ENDPOINT`, `S3_REGION`, `S3_ACCESS_KEY`, `S3_SECRET_KEY` | `http://garage:3900` | app |
| `OIDC_ISSUER`, `OIDC_CLIENT_ID`, `OIDC_CLIENT_SECRET` | Keycloak realm URL | app (Auth) |
| `JWT_SIGNING_KEYS` | mounted JWK set (Secret) | app (Auth) |
| `AUTH_JWKS_URL`, `AUTH_TOKEN_URL`, `SYNC_CLIENT_ID`, `SYNC_CLIENT_SECRET` | `http://collab-app:8080/api/v1/auth/.well-known/jwks.json` | sync |
| `API_REQUEST_RATE`, `API_REQUEST_BURST` | `20`, `40` | app |
| `COLLAB_OTLP_ENABLED` | `true`; nothing is exported by default | app, sync, canvas-render |
| `OTEL_EXPORTER_OTLP_ENDPOINT` | `http://otel-collector:4318` (OTLP over HTTP) | app, sync, canvas-render |

## Planning assumptions (Proposed – confirm)

| Measure | Launch | Peak (within 2 years) |
| --- | --- | --- |
| Registered users | 500 | 5,000 |
| Workspaces | 20 | 100 |
| Concurrent connected clients | 300 | 2,000 |
| Chat messages per second, sustained | 5 | 50 |
| Editors in one canvas at once | 25 | 25 |
| Canvases open at once | 50 | 500 |

Targets: REST p95 under 200 ms; chat message from send to delivery p95 under 300 ms; canvas update relay p95 under 100 ms; 99.9% monthly availability during business hours.

Limits: upload 100 MB; canvas snapshot 10 MB; message text 40,000 characters.

Retention: messages, documents and files are kept until a user or admin deletes them. Soft-deleted items are purged after 30 days. Workspace owners can put a legal hold on a workspace, which stops all purging and hard deletes until it is lifted.

## Open questions

- [ ] Keycloak: do we use the company’s existing Keycloak (which realm, who registers the client) or run our own on the cluster?
- [ ] Confirm the planning assumptions and retention rules above with product and legal.
- [x] Canvas sync framework: Hocuspocus, confirmed by the trial ([ADR](adr/261226-keep-hocuspocus-with-our-own-relay.md)).
- [ ] Update the system architecture doc to show one Spring Modulith app (app and worker deployments) instead of five services.
- [ ] Email notifications: in scope for a later release only, or never?
