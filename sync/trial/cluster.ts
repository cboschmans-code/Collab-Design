import { type ChildProcess, fork } from "node:child_process";
import { randomBytes } from "node:crypto";
import { once } from "node:events";
import { createServer } from "node:http";
import type { AddressInfo } from "node:net";
import { fileURLToPath } from "node:url";
import { Redis } from "ioredis";
import * as Y from "yjs";

export interface PodOptions {
  id: string;
  redisUrl: string;
  storeUrl: string;
  prefix: string;
  /** `extension`: the Redis extension of Hocuspocus. `stream`: relay the update that we log. */
  fanOut: "extension" | "stream";
  /** What to read first when opening a canvas. `snapshot` can miss edits, see the join test. */
  loadFirst: "log" | "snapshot";
  /** How old an edit in the log may get before any pod with the canvas open stores it. */
  sweepMs: number;
  /** Whether edits are logged at all. Without, the kill test has to find lost edits. */
  log: boolean;
  debounceMs: number;
  maxDebounceMs: number;
  maxMessageBytes: number;
}

export type PodCommand =
  | { type: "log"; delayMs?: number; broken?: boolean }
  | { type: "stats" | "expire" | "ask-tokens" | "read-only" | "close-with-code" | "drop" };

export interface PodStats {
  type: "stats";
  documents: number;
  connections: number;
  rssMb: number;
  heapMb: number;
  cpuPercent: number;
  loopP99Ms: number;
  logged: number;
  conflicts: number;
  logMs: number[];
  storeMs: number[];
  encodeMs: number[];
}

export const REDIS_URL = process.env["TRIAL_REDIS_URL"] ?? "redis://127.0.0.1:6379";

export interface Pod {
  url: string;
  process: ChildProcess;
  tell(command: PodCommand): void;
  stats(): Promise<PodStats>;
  kill(): void;
}

/** Stands in for the snapshot API of the Canvas module: versions, and a 409 for an old one. */
async function startStore() {
  const documents = new Map<string, { version: number; state: Buffer }>();
  const server = createServer((request, response) => {
    const name = (request.url ?? "/").slice(1);
    const known = documents.get(name) ?? { version: 0, state: Buffer.alloc(0) };
    if (request.method === "GET") {
      response.writeHead(200, { "x-version": known.version }).end(known.state);
      return;
    }
    const chunks: Buffer[] = [];
    request.on("data", (chunk: Buffer) => chunks.push(chunk));
    request.on("end", () => {
      const current = documents.get(name)?.version ?? 0;
      if (Number(request.headers["x-base-version"]) !== current) {
        response.writeHead(409).end();
        return;
      }
      documents.set(name, { version: current + 1, state: Buffer.concat(chunks) });
      response.writeHead(204, { "x-version": current + 1 }).end();
    });
  });
  server.listen(0, "127.0.0.1");
  await once(server, "listening");
  return { documents, server, url: `http://127.0.0.1:${(server.address() as AddressInfo).port}` };
}

/** Some pods that share a Redis and a store. */
export class Cluster {
  readonly pods: Pod[] = [];
  readonly prefix = `trial:${randomBytes(6).toString("hex")}`;
  readonly redis = new Redis(REDIS_URL);

  private constructor(
    readonly store: Awaited<ReturnType<typeof startStore>>,
    private readonly options: Partial<PodOptions>,
  ) {}

  static async start(pods: number, options: Partial<PodOptions> = {}): Promise<Cluster> {
    const cluster = new Cluster(await startStore(), options);
    await Promise.all(Array.from({ length: pods }, () => cluster.addPod()));
    return cluster;
  }

  async addPod(): Promise<Pod> {
    const options: PodOptions = {
      id: randomBytes(4).toString("hex"),
      redisUrl: REDIS_URL,
      storeUrl: this.store.url,
      prefix: this.prefix,
      fanOut: "stream",
      log: true,
      loadFirst: "log",
      sweepMs: 60_000,
      debounceMs: 2_000,
      maxDebounceMs: 30_000,
      maxMessageBytes: 1_048_576,
      ...this.options,
    };
    const child = fork(fileURLToPath(new URL("./pod.ts", import.meta.url)), {
      env: { ...process.env, POD: JSON.stringify(options) },
      // A pod says a lot when it is refused something, which happens on purpose here.
      stdio: ["ignore", "ignore", process.env["TRIAL_VERBOSE"] ? "inherit" : "ignore", "ipc"],
    });
    const [ready] = (await once(child, "message")) as [{ port: number }];
    const pod: Pod = {
      url: `ws://127.0.0.1:${ready.port}`,
      process: child,
      tell: (command) => void child.send(command),
      stats: async () => {
        child.send({ type: "stats" } satisfies PodCommand);
        return ((await once(child, "message")) as [PodStats])[0];
      },
      kill: () => void child.kill("SIGKILL"),
    };
    this.pods.push(pod);
    return pod;
  }

  /** What is left when every pod is gone: the snapshot and the log. */
  async durable(name: string): Promise<Y.Doc> {
    const document = new Y.Doc();
    const entries = await this.redis.xrangeBuffer(`${this.prefix}:stream:${name}`, "-", "+");
    const state = this.store.documents.get(name)?.state;
    if (state) Y.applyUpdate(document, state);
    for (const [, fields] of entries) if (fields[1]) Y.applyUpdate(document, fields[1]);
    return document;
  }

  async stop() {
    for (const it of this.pods) it.kill();
    this.store.server.close();
    this.store.server.closeAllConnections();
    const keys = await this.redis.keys(`${this.prefix}:*`);
    if (keys.length > 0) await this.redis.del(keys);
    this.redis.disconnect();
  }
}
