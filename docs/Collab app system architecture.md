# Collab app system architecture

Dec 20, 2026

## Overview

The app is an internal collaboration platform that combines Slack-style messaging with a Figma-style shared design canvas. Teams talk in channels and threads, and co-edit designs in real time with live cursors and presence.

The backend is a set of Spring Boot services, one per domain: auth, messaging, canvas and assets, plus a background worker. Canvas co-editing uses the Yjs CRDT library. Merging happens in the browser, and a small Node sync service relays and stores document updates, because Yjs has no Java server.

Live delivery and durable work are kept apart. Redis pub/sub pushes chat messages and presence to connected clients. Kafka carries everything that must not be lost or that runs later: search indexing, thumbnails, notifications and exports.

The frontend is a React + TypeScript single-page app, with a PWA as the first mobile option. PostgreSQL is the system of record, and files live in S3-compatible object storage.

Everything is infrastructure-agnostic. The platform runs on on-prem Kubernetes first and can move to Azure later through configuration, not code changes.

## Original whiteboard sketch

*Diagram: First sketch: clients call one API, which hands slow work to a worker (first whiteboard sketch, tidied · 6 parts)*

Web\
Mobile\
API\
Queue\
Worker\
DB

The first whiteboard had web and mobile clients calling a single API, which wrote to one database and queued background work for a worker. The arrows are inferred; the original sketch had none. The full design below splits the API by domain and adds the real-time and canvas-sync layers the sketch didn’t cover.

## System diagram

*Diagram: Clients reach domain services; Redis carries live traffic, Kafka the rest (system architecture · 6 services, 2 messaging layers, 3 data stores)*

REST · WebSocket · Yjs sync\
Web app · React + TypeScript\
Mobile · PWA first\
Backend services\
Auth · Spring Boot\
Messaging · Spring Boot\
Canvas · Spring Boot\
Assets · Spring Boot\
Worker · Spring Boot\
Canvas sync · Node · Yjs\
Redis · Live fan-out (pub/sub), presence, sessions · Used by Messaging, Auth, Canvas sync\
Kafka · Events and background jobs, with replay · From Messaging, Canvas, Assets to Worker\
Data stores\
PostgreSQL · System of record: chat, users, · permissions, canvas snapshots\
Object storage · S3-compatible: uploads, · thumbnails, exports\
Search (later) · Postgres full-text first, · OpenSearch when needed

Canvas sync is the one non-Spring service, highlighted because it runs on Node. Services read and write the data stores directly; Redis carries what must arrive now, Kafka what must not be lost. Search is dashed because it starts inside PostgreSQL.

## Service breakdown

Five Spring Boot services and one Node service, each owning one domain and its own tables.

| Service | Runtime | Owns | Talks to |
| --- | --- | --- | --- |
| Auth | Spring Boot | Sign-in via the company identity provider (OIDC), users, workspaces, permissions, token issuing | PostgreSQL, Redis (sessions) |
| Messaging | Spring Boot + WebSocket/STOMP | Channels, threads, messages, reactions, read state, presence | PostgreSQL, Redis pub/sub, Kafka |
| Canvas | Spring Boot | Document metadata, sharing, versions, snapshots | PostgreSQL, object storage, Kafka |
| Canvas sync | Node (Yjs server) | Live Yjs updates and cursors per document | Redis, Canvas service (auth, snapshots) |
| Assets | Spring Boot | Uploads via presigned URLs, file metadata | Object storage, PostgreSQL, Kafka |
| Worker | Spring Boot (Spring Kafka) | Search indexing, thumbnails, notifications, exports, retention clean-up | Kafka, PostgreSQL, object storage |

The canvas sync service holds no business rules. It checks each connection with the Canvas service, relays updates between clients, and hands document state back to the Canvas service for snapshots.

## Data flows

Each flow saves first, then does live delivery and background work separately, so a slow consumer never delays the user.

### Sending a chat message

1. The client sends the message over its WebSocket (STOMP) connection to the Messaging service.
2. Messaging saves it to PostgreSQL.
3. Messaging publishes it on the channel’s Redis pub/sub topic. Every Messaging instance with members of that channel pushes it to their sockets.
4. Messaging writes a `message-created` event to Kafka, keyed by channel ID.
5. The Worker consumes the event, updates the search index and sends notifications for mentions and offline members.

### Editing the canvas together

1. Client A changes a shape. Yjs applies it locally and sends the update to the canvas sync service.
2. The sync service passes the update through Redis to every sync instance with clients on that document.
3. Client B receives the update and Yjs merges it, with no server-side conflict handling.
4. On a timer, or when the last client leaves, the sync service hands the document state to the Canvas service.
5. Canvas saves the snapshot and writes a `canvas-updated` event to Kafka, keyed by document ID, for indexing and thumbnails.

### Uploading a file

1. The client asks the Assets service for an upload URL.
2. Assets returns a presigned URL for object storage.
3. The client uploads straight to object storage, bypassing the backend.
4. The client confirms the upload. Assets saves the metadata to PostgreSQL and writes an `asset-uploaded` event to Kafka.
5. The Worker makes thumbnails, stores them in object storage and indexes the file name.

## Tech stack

Spring Boot on the backend is fixed; every other choice below was picked for the strongest fit alongside it.

| Layer | Choice | Why | Alternatives considered |
| --- | --- | --- | --- |
| Frontend | React + TypeScript | Largest ecosystem of canvas and real-time collaboration libraries | Angular (familiar to Java teams, few canvas libraries), Svelte (smallest ecosystem) |
| Mobile | PWA first | One codebase; go native only once a need is proven | React Native |
| Canvas co-editing | Yjs (CRDT) | Standard CRDT library; merging happens in the client | Automerge, a custom relay in Spring |
| Canvas sync server | Node Yjs server (sidecar) | Yjs has no Java server implementation | Spring relaying raw updates |
| Backend services | Spring Boot | Team standard | None |
| Real-time transport | Spring WebSocket + STOMP | Built into Spring | None |
| Live fan-out | Redis pub/sub | Already running Redis; Kafka can’t act as a STOMP broker | RabbitMQ as the STOMP broker relay |
| Events and jobs | Kafka | Durable log with replay, for reindexing, audit and retention | RabbitMQ (simpler, no replay), Redis Streams |
| Primary database | PostgreSQL | Relational for chat and permissions, JSONB/bytea for canvas snapshots, strong Spring Data support | MongoDB |
| Cache and presence | Redis | Sessions, presence, hot data | None |
| Search | PostgreSQL full-text first, OpenSearch later | Fewer moving parts at the start | OpenSearch / Elasticsearch from day one |
| Object storage | S3-compatible | Portable across on-prem and cloud | See Infrastructure |

## Infrastructure

The platform runs on on-prem Kubernetes first and may move to Azure later. On Azure we keep running our own components on AKS rather than switching to managed services, so the move changes the cluster, not the stack.

### Approach

Every service and every infrastructure component ships as a container image, deployed by the same Helm charts and operators to on-prem Kubernetes and later to AKS. Environments differ only in configuration: storage classes, load balancers, endpoints, credentials and sizes, held in values files, ConfigMaps and Secrets. Services talk to infrastructure over open protocols: Kafka, Redis, PostgreSQL and the S3 API.

### Component portability

| Component | Runs as (on-prem and AKS) | What changes on AKS |
| --- | --- | --- |
| Kafka | Kafka in KRaft mode via the Strimzi operator | Storage class and broker sizing |
| PostgreSQL | PostgreSQL via an operator such as CloudNativePG | Storage class; backup target |
| Redis | Redis on the cluster | Storage class, if persistence is on |
| Object storage | Garage, SeaweedFS or Ceph through the S3 API | Storage class and capacity |
| Search (later) | OpenSearch | Storage class and sizing |
| Secrets | Sealed Secrets or Vault | None |
| Ingress | The cluster’s ingress controller | Azure load balancer in front |

### Notes

- **Trade-off:** running our own stateful services means we own backups, upgrades, failover and capacity in both places. That is the price of an identical stack; managed services stay an option per component later.
- **Stateful workloads:** Kafka, PostgreSQL, object storage and search need persistent volumes, backups tested by restoring them, and replicas spread across nodes (and across Azure availability zones on AKS).
- **Object storage:** avoid MinIO. Its Community Edition is in maintenance mode and ships source-only, with no official binaries or images ([source](https://dev.to/alexandrev/minio-in-maintenance-mode-what-it-means-for-the-community-edition-oem-users-and-open-source-3o4j)).
- **Topics:** a few to start (`messages`, `canvas`, `assets`, `notifications`), keyed by channel or document ID so each stays in order. Every consumer gets retries and a dead-letter topic.
- **Scaling:** scale Worker instances on Kafka consumer lag, and Messaging and canvas sync on open connections.
- **Observability:** OpenTelemetry from every service, including the Node sync service, exported to a backend that runs on the cluster too.

## Open questions

- [ ] When do we move to Azure, and who owns operating the stateful services (Kafka, PostgreSQL, storage)?
- [ ] How many users and workspaces at launch, and at peak?
- [ ] Which identity provider do we sign in with?
- [ ] What retention, export and legal-hold rules apply to internal chat?
- [ ] Is mobile needed at launch, or is a PWA enough for now?
- [x] Do we build the canvas editor on Konva or PixiJS, or license one? → PixiJS 8, our own editor (see the Web frontend doc)
- [ ] Why build instead of integrating Slack and Figma? Write down the reason, because it sets the priorities.
