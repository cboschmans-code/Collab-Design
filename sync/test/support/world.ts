import { type ChildProcess, fork } from "node:child_process";
import { fileURLToPath } from "node:url";
import { Redis } from "ioredis";
import { randomUUID } from "node:crypto";
import { type AddressInfo, connect, createServer, type Server, type Socket } from "node:net";
import { once } from "node:events";
import { inject } from "vitest";
import type { SyncService } from "../../src/service.js";
import { FakeCanvas } from "./canvas.js";
import { Client, sleep } from "./client.js";
import { type PodOptions, startPod } from "./pods.js";

/** Canvas, Redis, some pods and some people. Everything goes away with `end`. */
export class World {
  readonly redis = new Redis(inject("redis"));
  private readonly pods: SyncService[] = [];
  private readonly children: ChildProcess[] = [];
  private readonly clients: Client[] = [];

  private constructor(readonly canvas: FakeCanvas) {}

  static async start(): Promise<World> {
    return new World(await FakeCanvas.start());
  }

  async pod(options: PodOptions = {}): Promise<SyncService> {
    const { config = {}, intervals = {}, redis = inject("redis") } = options;
    const pod = await startPod(this.canvas.url, { config, intervals, redis });
    this.pods.push(pod);
    await ready(pod.port);
    return pod;
  }

  /** A pod in a process of its own, to kill, or to see its telemetry. */
  async process(options: PodOptions = {}): Promise<{ port: number; kill(): void }> {
    const { config = {}, intervals = {}, redis = inject("redis") } = options;
    const pod = { canvasUrl: this.canvas.url, options: { config, intervals, redis } };
    const child = fork(fileURLToPath(new URL("./pod.ts", import.meta.url)), {
      env: { ...process.env, POD: JSON.stringify(pod) },
      execArgv: ["--import", "tsx"],
      stdio: ["ignore", "ignore", process.env["VERBOSE"] ? "inherit" : "ignore", "ipc"],
    });
    this.children.push(child);
    const [{ port }] = (await once(child, "message")) as [{ port: number }];
    await ready(port);
    return { port, kill: () => void child.kill("SIGKILL") };
  }

  /** Someone with a name and access of their own. */
  async open(
    pod: { port: number },
    documentId: string,
    access: "EDIT" | "VIEW" = "EDIT",
    name = "Ada",
  ): Promise<Client & { userId: string }> {
    const userId = randomUUID();
    this.canvas.get(documentId).access.set(userId, access);
    return Object.assign(
      this.connect(pod, documentId, () => this.canvas.tokenFor(userId, { name })),
      { userId },
    );
  }

  connect(
    pod: { port: number },
    documentId: string,
    token: string | (() => Promise<string>),
  ): Client {
    const client = new Client(pod.port, documentId, token);
    this.clients.push(client);
    return client;
  }

  /** What Canvas and Auth publish. */
  tell(channel: string, message: unknown): Promise<number> {
    return this.redis.publish(`collab:${channel}`, JSON.stringify(message));
  }

  logLength(documentId: string): Promise<number> {
    return this.redis.xlen(`collab:canvas:stream:${documentId}`);
  }

  async end(): Promise<void> {
    for (const it of this.clients) it.destroy();
    for (const it of this.children) it.kill("SIGKILL");
    this.canvas.down = false;
    await Promise.all(this.pods.map((it) => it.stop()));
    this.redis.disconnect();
    this.canvas.stop();
  }
}

/** A way to Redis that can be cut off. */
export class RedisCable {
  private readonly sockets = new Set<Socket>();
  private readonly server: Server;
  private isCut = false;

  private constructor() {
    this.server = createServer((socket) => {
      if (this.isCut) {
        socket.destroy();
        return;
      }
      const redis = connect(inject("redis"));
      for (const [from, to] of [
        [socket, redis],
        [redis, socket],
      ] as const) {
        this.sockets.add(from);
        from.pipe(to);
        from.on("error", () => undefined);
        from.on("close", () => to.destroy());
      }
    });
  }

  static async lay(): Promise<RedisCable> {
    const cable = new RedisCable();
    cable.server.listen(0, "127.0.0.1");
    await once(cable.server, "listening");
    return cable;
  }

  get address() {
    return { host: "127.0.0.1", port: (this.server.address() as AddressInfo).port };
  }

  cut(): void {
    this.isCut = true;
    for (const it of this.sockets) it.destroy();
    this.sockets.clear();
  }

  repair(): void {
    this.isCut = false;
  }

  remove(): void {
    this.cut();
    this.server.close();
  }
}

async function ready(port: number) {
  while (!(await fetch(`http://127.0.0.1:${port}/readyz`)).ok) await sleep(10);
}
