# Collab app – co-editing trial

Dec 26, 2026

## Outcome

**Recommendation: keep Hocuspocus 4, without a fork, but replace its Redis extension with a small relay of our own.** Approved on Dec 26, 2026, with the settings under “Settings” ([ADR](adr/261226-keep-hocuspocus-with-our-own-relay.md)).

- No confirmed edit was lost in 100 kills of a pod in the middle of editing.
- With 500 open canvases on two pods, 95% of edits reach the others within 26 ms (target: 300 ms), if snapshots wait 10 s. With the 2 s of the spec it takes 943 ms, and the target is missed.
- With Hocuspocus’s own Redis extension, two pods sometimes keep showing different canvases. With our relay that did not happen.
- 2,000 open canvases per pod do not fit in 2 GiB. About 500 small ones do.

The trial ran on one machine (8 cores) with one Redis, made-up canvases and simulated people. It compares designs and finds faults; it does not size production. The code is in `sync/trial/`.

## The questions of the sync doc

| Question | Answer |
| --- | --- |
| Can a hook wait for the log before an edit is applied and relayed? | Yes. Use `beforeSync` instead of `beforeHandleMessage`: it runs after decoding, gets the bare update, and is awaited before anything is applied. No fork is needed. |
| Does `onTokenSync` cover refreshing tokens? | Yes. The client can send a token by itself, the server can ask for one, and the hook can change the access. `token.refresh` is not needed. |
| Hocuspocus, y-sweet or yhub? | Hocuspocus, see below. |
| Sticky routing by canvas? | Not needed to meet the target. It saves about 30% CPU and 35% memory, so it is worth trying when we grow. |
| Is the extra hop through Canvas too expensive? | No. Sending a snapshot over HTTP took 2 ms for 0.8 MB and 7 ms for 8 MB, against 30 ms and 384 ms for making it. This was to a stub, without the network or PostgreSQL. |
| Do the limits hold? | Not all, see “Settings”. |

## Alternatives

Compared on their documentation, licence and activity; only Hocuspocus was run.

| | Hocuspocus 4.11 | y-sweet 0.9.1 | yhub 0.12.1 |
| --- | --- | --- | --- |
| Licence | MIT | MIT | AGPL, or a paid licence |
| Latest release | Dec 16, 2026 | Sep 16, 2025 | Dec 11, 2026; calls itself beta |
| When an edit is durable | When our hook has logged it | Saved to object storage every 10 s by default | Appended to a Redis stream first, as in our design |
| Fit | Hooks for everything we need, in Node | Rust server with its own storage and tokens; we found no hooks for our access rules or log | Closest design, but built on release candidates of the next Yjs |

yhub is worth another look if its licence is acceptable and it leaves beta.

## Results

### Correctness

| Test | Our relay | Hocuspocus’s Redis extension |
| --- | --- | --- |
| Killing a pod 100 times: confirmed edits lost | 0 of 7,312 | 0 of 3,852 |
| The same without the log, to check the test | all lost | all lost |
| 200 rounds of three people editing at random with dropped connections: rounds in which the pods stay different | 0 | 1 |
| Redis down for 2 s: edits missing afterwards | 0 of 854 | 0 of 854 |

The difference between pods showed up in each of the last three runs with the extension (3 of 460 rounds in all), and never with our relay (0 of 460). Nothing was missing from storage. It lasted for the 23 s that we waited. We did not look for the cause; it may also be in how our test pod uses the extension.

### Load

500 canvases, 25 editors on the busiest, 1,023 connections, two pods. Every editor commits an edit per second or two and moves the cursor up to 20 times per second. One run of 15 s each.

| Setup | An edit reaches the others, p50 / p95 / p99 | CPU per pod (of one core) | Memory per pod |
| --- | --- | --- | --- |
| Our relay, snapshot after 2 s | 103 / 943 / 1,190 ms | 127–141% | 1.9 GB |
| Our relay, snapshot after 10 s | 1 / 26 / 445 ms | 70% | 1.7 GB |
| Redis extension, snapshot after 10 s | 5 / 141 / 498 ms | 92% | 1.6 GB |
| Our relay, one pod per canvas | 1 / 7 / 69 ms | 45–56% | 1.0 GB |
| Our relay, plus 100 viewers on the busiest | 17 / 147 / 373 ms | 86–89% | 1.7–2.3 GB |

All canvases were opened within seconds of each other, so the times for opening one under load say little and are left out.

### Cost of one canvas

| Shapes | State | Memory on the pod | Opening | CPU of a snapshot |
| --- | --- | --- | --- | --- |
| 300 | 0.1 MB | 3 MB | 21 ms | 7 ms |
| 2,000 | 0.8 MB | 17 MB | 102 ms | 30 ms |
| 10,000 | 3.8 MB | 116 MB | 0.5 s | 154 ms |
| 20,000 | 7.9 MB | 202 MB | 1.1 s | 384 ms |
| 40,000 | 15.8 MB | 381 MB | 2.4 s | 802 ms |

While a pod makes a snapshot, nobody on that pod gets edits. The projection still has to be added to these times. Opening a canvas with a full log of 5,000 edits took 0.26 s.

## Faults found in the design

These are corrected in the sync doc.

1. **Loading read the snapshot before the log.** If another pod stores and trims in between, an edit is in neither. When we provoked it, 247 of 813 people who opened a canvas missed the last edit. With the log read first: 0 of 848.
2. **Nobody stored what a killed pod left in the log.** The edits were safe, but stayed out of the snapshot, search and thumbnails until the next edit. A pod now stores them when it opens a canvas with a log, and checks its open canvases every so often.
3. **Refusing an edit in a hook only closes the document, not the socket.** The client then stays connected, and does not send the edit again. The pod has to close the socket.
4. **Close codes do not arrive.** Hocuspocus sends its own closing message, which the client reports as code 1000 with our text as the reason. Closing the socket itself does deliver the code.

For the web app:

- Calling `connect()` right after `disconnect()` does nothing while the old socket is still closing, and the client stays offline. Wait for the status `disconnected`.
- A message over the maximum is refused below Hocuspocus, with code 1009, and the client keeps retrying (17 times in a second with our short delays). This also hits someone who worked offline: everything they did comes in one message.

## Settings

| Setting | Spec before | Now | Why |
| --- | --- | --- | --- |
| Relay between pods | Redis extension | Our own, about 60 lines | Pods stayed different; also 25% less CPU |
| Snapshot after the last edit | 2 s | 10 s | Decides whether we meet the target. The log already keeps the edits safe |
| Longest wait for a snapshot | 30 s | 30 s | Measured, and within the 60 s target |
| Validating a snapshot | Load it into a new document | Read the state vector from the encoded bytes | Saves about a third of the CPU, but finds fewer kinds of damage |
| Largest message | 1 MB | 10 MB, and no retry in the web app after a 1009 | Otherwise offline work can become impossible to send |
| Open canvases per pod | 2,000 | 400, and not ready above 1.5 GiB of heap, as now | 500 small ones already use 1.3 GB of heap |
| Editors, viewers per canvas | 25, 100 | Keep | Measured together: p95 of 147 ms |
| Size of a canvas | 10 MB soft, 20 MB hard | Keep for now | Works, but a snapshot of 16 MB holds up the pod for 0.8 s |

RFC-0001 was approved on the same day. Still open: which team owns the service.

## Not tested

- A graceful shutdown (`SIGTERM`), failover of Redis through Sentinel, and Redis losing its last second of writes.
- The real Canvas module, the projection, and real browsers.
- Several machines, a real network, and runs longer than a minute.

## Running it again

With Docker, from the repository root:

```bash
docker run -d --name trial-redis -p 127.0.0.1:16379:6379 redis:8.12.2 redis-server --appendonly yes --appendfsync everysec
export TRIAL_REDIS_URL=redis://127.0.0.1:16379
pnpm --filter @collab/sync trial hooks             # also: kill, join, converge, load, sizes, redis
pnpm --filter @collab/sync trial converge extension 200   # the fan-out (stream or extension) and the number of rounds
pnpm --filter @collab/sync trial load stream often        # load also takes: sticky, viewers
TRIAL_REDIS_STOP="docker kill trial-redis" TRIAL_REDIS_START="docker start trial-redis" pnpm --filter @collab/sync trial redis
docker rm -f trial-redis
```

Run `load` alone: other work on the machine changes its results.

Sources: [Hocuspocus](https://github.com/ueberdosis/hocuspocus), [y-sweet](https://github.com/jamsocket/y-sweet), [yhub](https://github.com/yjs/yhub).
