---
title: Platform versions
checked: 2026-12-24
purpose: Runtimes, servers, operators and base images to check for security patches and updates
---

# Platform versions

The `yaml` block is the data. It covers what we run or build on, not individual packages. The one framework in it is Spring Boot, because its support windows are short.

## Fields

- `status`: `decided` (in the design), `proposed` (in the design, marked to confirm), `candidate` (one of several options), `later` (not in the first build).
- `docs_pin`: the version the design docs give, or `none`.
- `track`: the release line to follow. Where the docs pin none, this line is a proposal.
- `current`: newest stable release in `track` on the `checked` date.
- `released`: release date of `current`. `date_basis` says when it is a substitute, such as an image push date.
- `line_eol`: end of free security support for `track`. `null` means no date found.
- `newest_line`: newest stable release of the product, in any line.
- `notified_current`, `notified_newest_line`: the `current` and `newest_line` last posted to the `stack-updates` Slack channel. The first values, from 2026-12-24, are a starting point and were not posted.
- `image`: image to run. Without a tag, choose one that matches `current`. Tags on quay.io and ghcr.io were not confirmed on the `checked` date; confirm one before you pin it.
- `check`: where to look, best source first.
- `docs`: design docs that name it, as "Collab app – <name>.md" or "Collab app system architecture.md".

## How to check for updates

Use the skill in `.claude/skills/check-platform-updates/SKILL.md`. It finds new versions, posts them to Slack and updates this file.

- Change a `notified_` field only after the version was posted. Otherwise the update is missed or posted twice.
- Change `track` only when a person decides to move.
- Before you move to a new Kubernetes, Kafka or PostgreSQL version, check the ranges in the `kubernetes`, `strimzi`, `keda` and `cloudnative-pg` notes.

Base images are also rebuilt under the same tag for OS fixes. Once images are pinned by digest, compare digests as well as versions.

## Platforms

```yaml
- id: java
  name: "Java (Eclipse Temurin)"
  status: decided
  role: "Runtime of the app and worker image"
  docs_pin: "25 (LTS)"
  track: "25"
  current: "25.0.5.1+2"
  released: "2026-11-18"
  line_eol: "2033-09-30"
  newest_line: "27.0.1.1+4"
  notified_current: "25.0.5.1+2"
  notified_newest_line: "27.0.1.1+4"
  image: "eclipse-temurin:25.0.5.1_2-jre"
  check: ["https://endoflife.date/api/v1/products/eclipse-temurin/", "https://hub.docker.com/v2/repositories/library/eclipse-temurin/tags?page_size=100&ordering=last_updated&name=25"]
  docs: ["shared contracts and conventions"]
  notes: "The docs name Java 25, not a distribution. Temurin is Jib's default base image. 27 is not LTS. transactional-either-spring-boot 1.1.0 needs Java 27, so stay on 1.0.0 while on 25. The number after + or _ is a build number, so 25.0.5.1+2 is newer than 25.0.5+8."

- id: spring-boot
  name: "Spring Boot"
  status: decided
  role: "Application framework; tracked because each line has a short support window"
  docs_pin: "4.x"
  track: "4.2"
  current: "4.2.1"
  released: "2026-12-17"
  line_eol: "2027-12-31"
  newest_line: "4.2.1"
  notified_current: "4.2.1"
  notified_newest_line: "4.2.1"
  image: null
  check: ["https://endoflife.date/api/v1/products/spring-boot/", "https://spring.io/projects/spring-boot"]
  docs: ["shared contracts and conventions"]
  notes: "4.0 support ends 2026-12-31; 4.1 ends 2027-07-31. 4.2 supports Java 17 to 27. The Vavr ADR tested rollback on 4.0.1 only, so repeat that test on 4.2."

- id: nodejs
  name: "Node.js"
  status: decided
  role: "Runtime of canvas sync and canvas-render"
  docs_pin: "24 LTS"
  track: "24"
  current: "24.24.0"
  released: "2026-12-07"
  line_eol: "2028-04-30"
  newest_line: "26.15.1"
  notified_current: "24.24.0"
  notified_newest_line: "26.15.1"
  image: "node:24.24.0-trixie-slim"
  check: ["https://nodejs.org/dist/index.json", "https://endoflife.date/api/v1/products/nodejs/"]
  docs: ["shared contracts and conventions", "Canvas sync service"]
  notes: "24 is in maintenance since 2026-10-20; 26 is the newest LTS (EOL 2029-04-30). In index.json, security=true marks a security release. The docs name node:24-slim, which is Debian 12; see debian."

- id: debian
  name: "Debian (base of the Node image)"
  status: decided
  role: "OS layer of the sync image"
  docs_pin: "12, through node:24-slim"
  track: "13"
  current: "13.8"
  released: "2026-11-21"
  line_eol: "2028-08-09"
  newest_line: "13.8"
  notified_current: "13.8"
  notified_newest_line: "13.8"
  image: null
  check: ["https://endoflife.date/api/v1/products/debian/"]
  docs: ["Canvas sync service"]
  notes: "Debian 12 left regular security support on 2026-07-11 (LTS until 2028-06-30). node:24-trixie-slim is Debian 13. OS fixes arrive as rebuilds of the same tag, so compare digests too."

- id: postgresql
  name: "PostgreSQL"
  status: decided
  role: "System of record and full-text search"
  docs_pin: "17"
  track: "17"
  current: "17.12"
  released: "2026-11-12"
  line_eol: "2029-11-08"
  newest_line: "19.0"
  notified_current: "17.12"
  notified_newest_line: "19.0"
  image: "ghcr.io/cloudnative-pg/postgresql"
  check: ["https://www.postgresql.org/support/versioning/", "https://endoflife.date/api/v1/products/postgresql/"]
  docs: ["shared contracts and conventions", "system architecture"]
  notes: "CloudNativePG 1.31.0 defaults to PostgreSQL 19.0, so set the image explicitly to stay on 17. A major upgrade needs a migration."

- id: cloudnative-pg
  name: "CloudNativePG operator"
  status: decided
  role: "Runs PostgreSQL on Kubernetes"
  docs_pin: "none"
  track: "1.31"
  current: "1.31.0"
  released: "2026-12-10"
  line_eol: "~2027-06"
  newest_line: "1.31.0"
  notified_current: "1.31.0"
  notified_newest_line: "1.31.0"
  image: "ghcr.io/cloudnative-pg/cloudnative-pg:1.31.0"
  check: ["https://cloudnative-pg.io/releases/", "https://raw.githubusercontent.com/cloudnative-pg/cloudnative-pg/main/docs/src/supported_releases.md"]
  docs: ["shared contracts and conventions", "system architecture"]
  notes: "Supports Kubernetes 1.35 to 1.37 and PostgreSQL 15 to 19. 1.30.3 is the patch for the previous line (EOL 2027-03-10)."

- id: kafka
  name: "Apache Kafka (KRaft)"
  status: decided
  role: "Events and background jobs"
  docs_pin: "none"
  track: "4.4"
  current: "4.4.0"
  released: "2026-10-22"
  line_eol: null
  newest_line: "4.4.0"
  notified_current: "4.4.0"
  notified_newest_line: "4.4.0"
  image: "supplied by Strimzi"
  check: ["https://kafka.apache.org/community/downloads/", "https://archive.apache.org/dist/kafka/"]
  docs: ["system architecture", "shared contracts and conventions"]
  notes: "Upgrade only to a version that the installed Strimzi supports. 4.3.2 and 4.2.2 are the patches for older lines."

- id: strimzi
  name: "Strimzi operator"
  status: decided
  role: "Runs Kafka on Kubernetes"
  docs_pin: "none"
  track: "1.4"
  current: "1.4.0"
  released: "2026-12-14"
  line_eol: null
  newest_line: "1.4.0"
  notified_current: "1.4.0"
  notified_newest_line: "1.4.0"
  image: "quay.io/strimzi/operator:1.4.0"
  check: ["https://strimzi.io/downloads/", "https://raw.githubusercontent.com/strimzi/strimzi-kafka-operator/main/CHANGELOG.md"]
  docs: ["system architecture"]
  notes: "Supports Kafka 4.3.0 to 4.4.0 (default 4.4.0) and Kubernetes 1.32 to 1.37. Its images on Docker Hub stopped in 2020. The top section of the changelog can be a version that is not released yet."

- id: redis
  name: "Redis (with Sentinel)"
  status: decided
  role: "Live fan-out, presence, sessions, update streams"
  docs_pin: "none"
  track: "8.12"
  current: "8.12.2"
  released: "2026-12-08"
  line_eol: null
  newest_line: "8.12.2"
  notified_current: "8.12.2"
  notified_newest_line: "8.12.2"
  image: "redis:8.12.2"
  check: ["https://redis.io/docs/latest/operate/oss_and_stack/install/version-mgmt/", "https://endoflife.date/api/v1/products/redis/"]
  docs: ["shared contracts and conventions", "Canvas sync service"]
  notes: "8.12 is a standard release: support ends 6 months after the next minor. For fewer upgrades, 8.2 is an extended release (8.2.13, EOL 2030-09-01)."

- id: apicurio-registry
  name: "Apicurio Registry"
  status: decided
  role: "Avro schema registry"
  docs_pin: "none"
  track: "3.4"
  current: "3.4.1"
  released: "2026-12-14"
  line_eol: null
  newest_line: "3.4.1"
  notified_current: "3.4.1"
  notified_newest_line: "3.4.1"
  image: "apicurio/apicurio-registry:3.4.1"
  check: ["https://hub.docker.com/v2/repositories/apicurio/apicurio-registry/tags?page_size=100&ordering=last_updated&name=3."]
  docs: ["shared contracts and conventions", "Worker module"]
  date_basis: "image push"

- id: keycloak
  name: "Keycloak"
  status: decided
  role: "OIDC sign-in"
  docs_pin: "none"
  track: "26.8"
  current: "26.8.4"
  released: "2026-12-21"
  line_eol: null
  newest_line: "26.8.4"
  notified_current: "26.8.4"
  notified_newest_line: "26.8.4"
  image: "quay.io/keycloak/keycloak:26.8.4"
  check: ["https://www.keycloak.org/downloads", "https://endoflife.date/api/v1/products/keycloak/"]
  docs: ["Auth module", "shared contracts and conventions"]
  notes: "Open question in the docs: the company's instance or our own. If it is the company's, its owner patches it. 26.8.4 fixes 18 security issues. A line loses support when the next minor ships."

- id: clamav
  name: "ClamAV"
  status: decided
  role: "Virus scan of uploads"
  docs_pin: "none"
  track: "1.5"
  current: "1.5.5"
  released: "2026-11-17"
  line_eol: null
  newest_line: "1.5.5"
  notified_current: "1.5.5"
  notified_newest_line: "1.5.5"
  image: "clamav/clamav:1.5.5"
  check: ["https://www.clamav.net/downloads", "https://docs.clamav.net/faq/faq-eol.html"]
  docs: ["Worker module"]
  date_basis: "download file date"
  notes: "1.4.7 is the LTS alternative (EOL 2027-08-15). 1.5 is supported until 4 months after 1.7. freshclam updates signatures separately; very old engines are blocked from them."

- id: nginx-unprivileged
  name: "nginx (unprivileged image)"
  status: decided
  role: "Serves the web app"
  docs_pin: "none"
  track: "1.30 (stable)"
  current: "1.30.9"
  released: "2026-12-21"
  line_eol: null
  newest_line: "1.31.11"
  notified_current: "1.30.9"
  notified_newest_line: "1.31.11"
  image: "nginx/nginx-unprivileged:1.30.9"
  check: ["https://nginx.org/en/download.html", "https://hub.docker.com/v2/repositories/nginx/nginx-unprivileged/tags?page_size=100&ordering=last_updated&name=1.30"]
  docs: ["Web frontend"]
  date_basis: "image push"
  notes: "Even minors are stable, odd ones mainline. On Docker Hub, use nginx/, not nginxinc/: the old location stopped at 1.30.6 and 1.31.7."

- id: opentelemetry-collector
  name: "OpenTelemetry Collector"
  status: decided
  role: "Receives traces, metrics and logs"
  docs_pin: "none"
  track: "0.x"
  current: "0.167.0"
  released: "2026-12-11"
  line_eol: null
  newest_line: "0.167.0"
  notified_current: "0.167.0"
  notified_newest_line: "0.167.0"
  image: "otel/opentelemetry-collector-contrib:0.167.0"
  check: ["https://hub.docker.com/v2/repositories/otel/opentelemetry-collector-contrib/tags?page_size=100&ordering=last_updated&name=0."]
  docs: ["shared contracts and conventions", "Canvas sync service"]
  date_basis: "image push"
  notes: "Ignore nightly tags. The docs do not choose between the core and contrib images."

- id: kubernetes
  name: "Kubernetes"
  status: decided
  role: "Cluster, on-prem first and AKS later"
  docs_pin: "none"
  track: "1.36"
  current: "1.36.8"
  released: "2026-12-08"
  line_eol: "2027-06-28"
  newest_line: "1.38.0"
  notified_current: "1.36.8"
  notified_newest_line: "1.38.0"
  image: null
  check: ["https://kubernetes.io/releases/", "https://dl.k8s.io/release/stable-1.36.txt"]
  docs: ["system architecture"]
  notes: "1.36 is the newest line that CloudNativePG 1.31, Strimzi 1.4 and KEDA 2.21 all list. 1.37 is outside KEDA's tested range, 1.38 outside all three."

- id: keda
  name: "KEDA"
  status: decided
  role: "Scales the worker on Kafka lag"
  docs_pin: "none"
  track: "2.21"
  current: "2.21.2"
  released: "2026-12-15"
  line_eol: null
  newest_line: "2.21.2"
  notified_current: "2.21.2"
  notified_newest_line: "2.21.2"
  image: "ghcr.io/kedacore/keda:2.21.2"
  check: ["https://kedacore.github.io/charts/index.yaml", "https://keda.sh/docs/latest/operate/cluster/"]
  docs: ["Worker module"]
  notes: "Tested on Kubernetes 1.34 to 1.36. Its images on Docker Hub stopped in 2022."

- id: playwright
  name: "Playwright (Chromium)"
  status: decided
  role: "Thumbnails and exports in canvas-render"
  docs_pin: "none"
  track: "1.x"
  current: "1.66.1"
  released: "2026-12-17"
  line_eol: null
  newest_line: "1.66.1"
  notified_current: "1.66.1"
  notified_newest_line: "1.66.1"
  image: null
  check: ["https://registry.npmjs.org/playwright/latest", "https://mcr.microsoft.com/v2/playwright/tags/list"]
  docs: ["Worker module"]
  notes: "Carries Chromium, so update it often. In canvas-render it is the npm package playwright-core, which installs its Chromium on the Node image. Keep it equal to @playwright/test."

- id: garage
  name: "Garage"
  status: candidate
  role: "Object storage, option 1 (used in the docs' config example)"
  docs_pin: "none"
  track: "2.x"
  current: "2.6.0"
  released: "2026-11-24"
  line_eol: null
  newest_line: "2.6.0"
  notified_current: "2.6.0"
  notified_newest_line: "2.6.0"
  image: "dxflrs/garage:v2.6.0"
  check: ["https://hub.docker.com/v2/repositories/dxflrs/garage/tags?page_size=100&ordering=last_updated&name=v"]
  docs: ["system architecture", "shared contracts and conventions"]
  date_basis: "image push"

- id: seaweedfs
  name: "SeaweedFS"
  status: candidate
  role: "Object storage, option 2"
  docs_pin: "none"
  track: "4.x"
  current: "4.59"
  released: "2026-12-21"
  line_eol: null
  newest_line: "4.59"
  notified_current: "4.59"
  notified_newest_line: "4.59"
  image: "chrislusf/seaweedfs:4.59"
  check: ["https://hub.docker.com/v2/repositories/chrislusf/seaweedfs/tags?page_size=100&ordering=last_updated&name=4."]
  docs: ["system architecture"]
  date_basis: "image push"
  notes: "Releases about weekly."

- id: ceph
  name: "Ceph"
  status: candidate
  role: "Object storage, option 3"
  docs_pin: "none"
  track: "21.2 (Umbrella)"
  current: "21.2.2"
  released: "2026-12-21"
  line_eol: "2028-06-01"
  newest_line: "21.2.2"
  notified_current: "21.2.2"
  notified_newest_line: "21.2.2"
  image: "quay.io/ceph/ceph:v21.2.2"
  check: ["https://docs.ceph.com/en/latest/releases/"]
  docs: ["system architecture"]
  notes: "20.2.6 is the patch for the previous line (EOL 2027-06-01)."

- id: sealed-secrets
  name: "Sealed Secrets"
  status: candidate
  role: "Secrets, option 1"
  docs_pin: "none"
  track: "0.x"
  current: "0.41.2"
  released: "2026-10-26"
  line_eol: null
  newest_line: "0.41.2"
  notified_current: "0.41.2"
  notified_newest_line: "0.41.2"
  image: "bitnami/sealed-secrets-controller:0.41.2"
  check: ["https://hub.docker.com/v2/repositories/bitnami/sealed-secrets-controller/tags?page_size=100&ordering=last_updated&name=0."]
  docs: ["system architecture"]

- id: vault
  name: "HashiCorp Vault"
  status: candidate
  role: "Secrets, option 2"
  docs_pin: "none"
  track: "2.2"
  current: "2.2.3"
  released: null
  line_eol: null
  newest_line: "2.2.3"
  notified_current: "2.2.3"
  notified_newest_line: "2.2.3"
  image: "hashicorp/vault:2.2.3"
  check: ["https://releases.hashicorp.com/vault/index.json"]
  docs: ["system architecture"]
  notes: "In index.json, use plain x.y.z versions; suffixes such as +ent are other editions."

- id: opensearch
  name: "OpenSearch"
  status: later
  role: "Search, once PostgreSQL full-text is not enough"
  docs_pin: "none"
  track: "3.x"
  current: "3.10.1"
  released: "2026-12-15"
  line_eol: null
  newest_line: "3.10.1"
  notified_current: "3.10.1"
  notified_newest_line: "3.10.1"
  image: "opensearchproject/opensearch:3.10.1"
  check: ["https://hub.docker.com/v2/repositories/opensearchproject/opensearch/tags?page_size=100&ordering=last_updated&name=3."]
  docs: ["system architecture"]
  date_basis: "image push"
```

## Not chosen yet

Add an entry when the design settles these:

- Ingress controller: the docs say only "the cluster's ingress controller".
- Observability backend behind the OpenTelemetry Collector.
- Kubernetes distribution on-prem, and the operating system of its nodes.
