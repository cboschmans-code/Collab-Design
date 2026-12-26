# Keep Hocuspocus with our own relay between pods

## Status

Accepted, 2026-12-26

## Context

Several people edit one canvas at the same time through Yjs. The [canvas sync service](../Collab%20app%20–%20Canvas%20sync%20service.md) carries their edits between browsers and between its own pods. RFC-0001, approved on the same day, names Hocuspocus as the starting candidate and asks for a trial against y-sweet and yhub.

The design makes an edit durable by adding it to a Redis stream before anyone sees it. The framework must let us wait for that, check access on every connection, and refresh tokens. The spec also used Hocuspocus's Redis extension to pass edits between pods.

The [co-editing trial](../Collab%20app%20–%20co-editing%20trial.md) tested this on one machine with simulated people. Its figures compare designs and do not size production.

## Decision

We will build the canvas sync service on Hocuspocus 4, without a fork. We will not use `@hocuspocus/extension-redis`: a relay of our own passes edits and awareness between pods over Redis pub/sub, publishing each edit together with its entry in the stream.

- `beforeSync` can wait for the stream before an edit is applied, and `onTokenSync` covers token refresh. No confirmed edit was lost in 100 kills of a pod.
- With the Redis extension, two pods kept showing different canvases in 3 of 460 rounds of random editing. With our relay this happened in none.
- Our relay also used about 25% less CPU: 70% of a core per pod, against 92%.

A snapshot follows 10 s after the last edit instead of 2 s. With 500 open canvases, that brought the time in which 95% of edits reach the others from 943 ms to 26 ms, against a target of 300 ms.

## Consequences

**Positive**
- Hocuspocus stays behind our own wrapper with only documented hooks, so upgrades stay ordinary.
- There is one path for an edit: what is relayed is what was logged. A pod that lost its connection to Redis catches up from the stream.
- Pods need no lock to store a snapshot. Canvas refuses an outdated version with a 409, and the pod merges and tries again.

**Negative**
- We write, test and maintain the relay, including subscribing before loading and catching up after a reconnect. The convergence and kill tests of the trial have to become tests of the service.
- A canvas that only Redis has the last edits of stays that way for longer: 10 s after the last edit, and at most 30 s while people keep editing. The search index and thumbnails lag by as much.
- Validating a snapshot by its encoded state vector finds fewer kinds of damage than loading it into a new document.
- A pod holds every open canvas in memory. We cap it at 400 canvases in 2 GiB, where the spec said 2,000.
- We did not find the cause of the differences with the extension. It may be in how the trial used it.

**Revisit if**
- Pods with our relay end up with different canvases, in tests or in production.
- Memory or the relay limits growth. Routing everyone on a canvas to one pod saved about 30% CPU and 35% memory in the trial.
- yhub leaves beta and its licence is acceptable.

## Alternatives considered

### Hocuspocus with its Redis extension
No relay to maintain, and the vendor fixes its faults. It also lost no edits from storage, but pods stayed different and it used more CPU.

### yhub
Closest to our design: it adds each edit to a Redis stream first, and keeps no documents in memory. It is [AGPL or a paid licence, and calls itself beta](https://github.com/yjs/yhub). It was not run in the trial.

### y-sweet
An [MIT-licensed server in Rust](https://github.com/jamsocket/y-sweet) that stores to object storage. We found no hooks for our access rules or our log, and its latest release is from September 2025. It was not run in the trial.
