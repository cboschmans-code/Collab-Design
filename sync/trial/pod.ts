/**
 * One sync pod of the co-editing trial, as a process of its own so that it can be killed. It has the
 * durability, snapshots and fan-out of the sync doc on top of Hocuspocus, with stubs for the rest.
 */
import { Redis as RedisExtension } from "@hocuspocus/extension-redis";
import {
  type beforeSyncPayload,
  type Connection,
  type Document,
  type Extension,
  Server,
} from "@hocuspocus/server";
import { Redis } from "ioredis";
import { monitorEventLoopDelay } from "node:perf_hooks";
import { applyAwarenessUpdate, encodeAwarenessUpdate } from "y-protocols/awareness";
import { messageYjsSyncStep2, messageYjsUpdate } from "y-protocols/sync";
import * as Y from "yjs";
import type { PodCommand, PodOptions, PodStats } from "./cluster.js";

const options = JSON.parse(process.env["POD"] ?? "{}") as PodOptions;
const redis = new Redis(options.redisUrl, { maxRetriesPerRequest: 0, enableOfflineQueue: false });
redis.on("error", () => undefined); // every command reports its own failure
const streamKey = (name: string) => `${options.prefix}:stream:${name}`;
const versions = new Map<string, number>();

let logDelay = 0;
let logBroken = false;
let closeWithCode = false;
const stats = { logMs: [] as number[], storeMs: [] as number[], encodeMs: [] as number[] };
let logged = 0;
let conflicts = 0;

// Who may do what

interface Context {
  user: string;
  expiresAt: number;
}

/** A token is `user:EDIT|VIEW:expiry`. The real one is a JWT and a call to Canvas. */
function readToken(token: string): Context & { readOnly: boolean } {
  const [user = "", access, expiry] = token.split(":");
  const expiresAt = Number(expiry ?? Infinity);
  if ((access !== "EDIT" && access !== "VIEW") || expiresAt < Date.now()) {
    throw Object.assign(new Error("refused"), { code: 4401, reason: "4401" });
  }
  return { user, expiresAt, readOnly: access === "VIEW" };
}

const auth: Extension = {
  extensionName: "auth",
  onAuthenticate({ token, connectionConfig }) {
    const { user, expiresAt, readOnly } = readToken(token);
    connectionConfig.readOnly = readOnly;
    return Promise.resolve({ user, expiresAt });
  },
  onTokenSync({ token, connection }) {
    const { expiresAt, readOnly } = readToken(token);
    connection.readOnly = readOnly;
    (connection.context as Context).expiresAt = expiresAt;
    return Promise.resolve();
  },
};

function connections(): Connection[] {
  return [...server.hocuspocus.documents.values()].flatMap((it) => it.getConnections());
}

function end(connection: Connection, code: number) {
  connection.close({ code, reason: String(code) });
  if (closeWithCode) connection.webSocket.close(code, String(code));
}

// The durability point

/**
 * Throwing makes Hocuspocus drop the edit and leave the document, but the socket stays open and the
 * client does not come back. Closing the socket makes it reconnect, and send the edit again.
 */
function refuse(connection: Connection): Error {
  if (closeWithCode) connection.webSocket.close(1013, "not logged");
  return Object.assign(new Error("not logged"), { code: 1013, reason: "not logged" });
}

/** Nothing new: what a client sends on connecting when it is up to date. */
const isEmpty = (update: Uint8Array) => update.length <= 2;

const durability: Extension = {
  extensionName: "durability",
  priority: 2000,
  async beforeSync({ type, payload, connection, documentName }: beforeSyncPayload) {
    if (type !== messageYjsSyncStep2 && type !== messageYjsUpdate) return;
    if (connection.readOnly || isEmpty(payload)) return;
    const start = performance.now();
    if (options.log) {
      if (logDelay) await new Promise((resolve) => setTimeout(resolve, logDelay));
      if (logBroken) throw refuse(connection);
      const update = Buffer.from(payload);
      const work = redis.pipeline();
      work.xadd(streamKey(documentName), "*", "u", update);
      if (options.fanOut === "stream") work.publish(channel(documentName), frame(UPDATE, update));
      // Both commands go out together, and the reply to the first one is what counts.
      const [added] = (await work.exec().catch(() => null)) ?? [];
      if (!added || added[0]) {
        throw refuse(connection);
      }
    }
    logged++;
    stats.logMs.push(performance.now() - start);
  },
};

// Fan-out over the update that is logged anyway

const UPDATE = 0;
const AWARENESS = 1;
const ASK_AWARENESS = 2;
const podId = Buffer.from(options.id.padEnd(8).slice(0, 8));
const channel = (name: string) => `${options.prefix}:fan:${name}`;
const frame = (kind: number, body: Uint8Array) => Buffer.concat([podId, Buffer.from([kind]), body]);
const FROM_REDIS = { source: "redis" } as const;

function streamFanOut(): Extension {
  const subscriber = new Redis(options.redisUrl);
  subscriber.on("error", () => undefined);
  const open = new Map<string, Document>();
  const publish = (name: string, kind: number, body: Uint8Array) =>
    void redis.publish(channel(name), frame(kind, body)).catch(() => undefined);
  let connectedBefore = false;
  subscriber.on("ready", () => {
    // Redis keeps nothing for who was away, but the log has it.
    if (connectedBefore) {
      for (const [name, it] of open) {
        void subscriber
          .subscribe(channel(name))
          .then(() => load(name, it))
          .catch(console.error);
      }
    }
    connectedBefore = true;
  });
  subscriber.on("messageBuffer", (key: Buffer, message: Buffer) => {
    if (message.subarray(0, 8).equals(podId)) return;
    const name = key.toString().slice(channel("").length);
    const document = open.get(name);
    if (!document) return;
    const body = message.subarray(9);
    if (message[8] === UPDATE) Y.applyUpdate(document, body, FROM_REDIS);
    if (message[8] === AWARENESS) applyAwarenessUpdate(document.awareness, body, FROM_REDIS);
    if (message[8] === ASK_AWARENESS && document.awareness.states.size > 0) {
      const all = [...document.awareness.states.keys()];
      publish(name, AWARENESS, encodeAwarenessUpdate(document.awareness, all));
    }
  });
  return {
    extensionName: "stream-fan-out",
    priority: 1000,
    async onLoadDocument({ documentName, document }) {
      // Before the log is read, so that nothing falls in between.
      open.set(documentName, document);
      await subscriber.subscribe(channel(documentName));
      publish(documentName, ASK_AWARENESS, new Uint8Array());
    },
    onAwarenessUpdate({ documentName, document, added, updated, removed, transactionOrigin }) {
      if ((transactionOrigin as { source?: string } | null)?.source !== "redis") {
        const changed = [...added, ...updated, ...removed];
        publish(documentName, AWARENESS, encodeAwarenessUpdate(document.awareness, changed));
      }
      return Promise.resolve();
    },
    async afterUnloadDocument({ documentName }) {
      if (server.hocuspocus.documents.has(documentName)) return;
      open.delete(documentName);
      await subscriber.unsubscribe(channel(documentName));
    },
  };
}

// Snapshots

const url = (name: string) => `${options.storeUrl}/${name}`;

/**
 * Reads the log first: an edit leaves it only after it is in a snapshot, so what is not in the log
 * is in the snapshot that is read next. The other way round, an edit can be in neither.
 */
async function load(name: string, document: Y.Doc): Promise<boolean> {
  const read = async () => {
    const answer = await fetch(url(name));
    return { version: answer.headers.get("x-version"), body: await answer.arrayBuffer() };
  };
  const early = options.loadFirst === "snapshot" ? await read() : undefined;
  if (early) await new Promise((resolve) => setTimeout(resolve, 5));
  const entries = await redis.xrangeBuffer(streamKey(name), "-", "+");
  const { version, body } = early ?? (await read());
  versions.set(name, Number(version));
  if (body.byteLength > 0) Y.applyUpdate(document, new Uint8Array(body), FROM_REDIS);
  apply(document, entries);
  return entries.length > 0;
}

type Entries = [id: Buffer, fields: Buffer[]][];

function apply(document: Y.Doc, entries: Entries) {
  const updates = entries.flatMap(([, fields]) => (fields[1] ? [fields[1]] : []));
  document.transact(() => updates.forEach((it) => Y.applyUpdate(document, it)), FROM_REDIS);
}

/** Applies what is in the log, and returns the last entry. */
async function replay(name: string, document: Y.Doc): Promise<string | undefined> {
  const entries = await redis.xrangeBuffer(streamKey(name), "-", "+");
  apply(document, entries);
  return entries.at(-1)?.[0].toString();
}

function store(document: Document) {
  void server.hocuspocus.storeDocumentHooks(document, {
    instance: server.hocuspocus,
    clientsCount: document.getConnectionsCount(),
    document,
    lastContext: {} as Context,
    lastTransactionOrigin: FROM_REDIS,
    documentName: document.name,
  });
}

/** What a killed pod left in the log: whoever has the canvas open stores it. */
setInterval(() => {
  for (const [name, document] of server.hocuspocus.documents) {
    void redis
      .xrange(streamKey(name), "-", "+", "COUNT", 1)
      .then(([oldest]) => {
        if (oldest && Date.now() - parseInt(oldest[0]) > options.sweepMs) store(document);
      })
      .catch(() => undefined);
  }
}, options.sweepMs / 2);

const leftovers = new Set<string>();

const persistence: Extension = {
  extensionName: "persistence",
  async onLoadDocument({ documentName, document }) {
    if (await load(documentName, document)) leftovers.add(documentName);
  },
  afterLoadDocument({ documentName, document }) {
    if (leftovers.delete(documentName)) store(document);
    return Promise.resolve();
  },
  async onStoreDocument({ documentName: name, document }) {
    const last = await replay(name, document);
    if (!last) return;
    for (let attempt = 0; ; attempt++) {
      const start = performance.now();
      const state = Y.encodeStateAsUpdate(document);
      // Not by loading a copy: that costs more than the rest of the snapshot.
      if (!sameVector(Y.encodeStateVectorFromUpdate(state), Y.encodeStateVector(document))) {
        throw new Error("The snapshot does not match the document");
      }
      stats.encodeMs.push(performance.now() - start);
      const sent = performance.now();
      const answer = await fetch(url(name), {
        method: "POST",
        headers: { "x-base-version": String(versions.get(name) ?? 0) },
        body: Buffer.from(state),
      });
      stats.storeMs.push(performance.now() - sent);
      if (answer.status === 409 && attempt < 3) {
        conflicts++;
        await load(name, document);
        continue;
      }
      if (!answer.ok) throw new Error(`Snapshot: HTTP ${answer.status}`);
      versions.set(name, Number(answer.headers.get("x-version")));
      const [ms = "0", sequence = "0"] = last.split("-");
      await redis.xtrim(streamKey(name), "MINID", `${ms}-${Number(sequence) + 1}`);
      return;
    }
  },
};

const sameVector = (a: Uint8Array, b: Uint8Array) => {
  const [left, right] = [Y.decodeStateVector(a), Y.decodeStateVector(b)];
  return (
    left.size === right.size && [...left].every(([client, clock]) => right.get(client) === clock)
  );
};

// The server

const fanOut =
  options.fanOut === "stream"
    ? streamFanOut()
    : new RedisExtension({
        prefix: `${options.prefix}:hp`,
        createClient: () => {
          const client = new Redis(options.redisUrl);
          client.on("error", () => undefined);
          return client;
        },
      });

const server = new Server<Context>({
  port: 0,
  quiet: true,
  stopOnSignals: false,
  websocketOptions: { maxPayload: options.maxMessageBytes },
  debounce: options.debounceMs,
  maxDebounce: options.maxDebounceMs,
  unloadImmediately: false,
  extensions: [auth, durability, fanOut, persistence],
});

const loop = monitorEventLoopDelay({ resolution: 5 });
loop.enable();
let cpu = process.cpuUsage();
let since = performance.now();

process.on("message", (command: PodCommand) => {
  switch (command.type) {
    case "log":
      logDelay = command.delayMs ?? 0;
      logBroken = command.broken ?? false;
      break;
    case "close-with-code":
      closeWithCode = true;
      break;
    case "expire":
      for (const it of connections()) {
        if ((it.context as Context).expiresAt < Date.now()) end(it, 4401);
      }
      break;
    case "ask-tokens":
      for (const it of connections()) it.requestToken();
      break;
    case "read-only":
      for (const it of connections()) it.readOnly = true;
      break;
    case "drop": {
      const all = connections();
      const socket = all[Math.floor(Math.random() * all.length)]?.webSocket;
      (socket as { terminate?(): void } | undefined)?.terminate?.();
      break;
    }
    case "stats": {
      const used = process.cpuUsage(cpu);
      const elapsed = performance.now() - since;
      const memory = process.memoryUsage();
      process.send?.({
        type: "stats",
        documents: server.hocuspocus.getDocumentsCount(),
        connections: connections().length,
        rssMb: memory.rss / 1e6,
        heapMb: memory.heapUsed / 1e6,
        cpuPercent: ((used.user + used.system) / 1_000 / elapsed) * 100,
        loopP99Ms: loop.percentile(99) / 1e6,
        logged,
        conflicts,
        ...structuredClone(stats),
      } satisfies PodStats);
      cpu = process.cpuUsage();
      since = performance.now();
      loop.reset();
      logged = 0;
      for (const it of Object.values(stats)) it.length = 0;
    }
  }
});

await new Promise<void>((resolve) => redis.once("ready", resolve));
await server.listen();
process.send?.({ type: "ready", port: server.address.port });
