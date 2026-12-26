/** Many canvases and one busy one on two pods, and what a canvas costs. */
import { fork } from "node:child_process";
import { once } from "node:events";
import { cpus } from "node:os";
import { fileURLToPath } from "node:url";
import * as Y from "yjs";
import { canvasOf, Client, sleep } from "./client.js";
import { Cluster, type PodOptions } from "./cluster.js";
import type { PeopleResult, Person } from "./people.js";
import { check, percentile, report, spread } from "./report.js";

const DOCUMENTS = 500;
/** Long enough for every canvas to reach its longest wait for a snapshot. */
const SPREAD_MS = 30_000;

export async function load(
  fanOut: PodOptions["fanOut"],
  { viewers = 0, sticky = false, editors = 25, debounceMs = 10_000 } = {},
) {
  report.title(
    `${DOCUMENTS} canvases, ${editors} editors and ${viewers} viewers on the busiest (${fanOut} fan-out${sticky ? ", one pod per canvas" : ""}, snapshot after ${debounceMs / 1_000} s)`,
  );
  const cluster = await Cluster.start(2, { fanOut, debounceMs, maxDebounceMs: SPREAD_MS });
  const seed = (name: string, shapes: number) =>
    cluster.store.documents.set(name, { version: 1, state: Buffer.from(canvasOf(shapes)) });
  const people: Person[] = [];
  const add = (it: Omit<Person, "url">, pod: number) =>
    people.push({ ...it, url: cluster.pods[pod % 2]?.url ?? "" });
  seed("busy", 2_000);
  for (let it = 0; it < editors + viewers; it++) {
    const editor = it < editors;
    // Someone who looks on moves the mouse too, but less.
    add({ name: "busy", editor, edits: editor ? 1 : 0, cursors: editor ? 20 : 2 }, sticky ? 0 : it);
  }
  for (let it = 1; it < DOCUMENTS; it++) {
    const name = `canvas-${it}`;
    seed(name, 300);
    add({ name, editor: true, edits: 0.5, cursors: 5 }, it);
    add({ name, editor: true, edits: 0, cursors: 1 }, sticky ? it : it + 1);
  }
  const processes = Math.min(4, Math.max(1, cpus().length - 4));
  const results = await Promise.all(
    Array.from({ length: processes }, async (_, index) => {
      const child = fork(fileURLToPath(new URL("./people.ts", import.meta.url)), {
        stdio: ["ignore", "ignore", process.env["TRIAL_VERBOSE"] ? "inherit" : "ignore", "ipc"],
      });
      child.send({
        people: people.filter((_, it) => it % processes === index),
        spreadMs: SPREAD_MS,
      });
      await once(child, "message");
      await sleep(SPREAD_MS + 3_000);
      if (index === 0) await Promise.all(cluster.pods.map((it) => it.stats())); // start counting
      const [result] = (await once(child, "message")) as [PeopleResult];
      return { child, result };
    }),
  );
  const pods = await Promise.all(cluster.pods.map((it) => it.stats()));
  results.forEach(({ child }) => child.kill());
  const all = (key: "relayMs" | "confirmMs" | "cursorMs" | "openMs") =>
    results.flatMap(({ result }) => result[key]);

  report.note(`${people.length} connections; times are p50 / p95 / p99 in ms`);
  report.note(`an edit reaches the others: ${spread(all("relayMs"))}`);
  report.note(`an edit is confirmed: ${spread(all("confirmMs"))}`);
  report.note(`a cursor reaches the others: ${spread(all("cursorMs"))}`);
  report.note(`opening a canvas: ${spread(all("openMs"))}`);
  for (const pod of pods) {
    report.note(
      `pod: CPU ${pod.cpuPercent.toFixed(0)}% of a core, ${pod.rssMb.toFixed(0)} MB (heap ${pod.heapMb.toFixed(0)}), ` +
        `event loop p99 ${pod.loopP99Ms.toFixed(0)} ms, log ${spread(pod.logMs)}, ` +
        `encode ${spread(pod.encodeMs)}, store ${spread(pod.storeMs)}, ` +
        `${pod.storeMs.length} snapshots, ${pod.conflicts} conflicts`,
    );
  }
  const busiest = Math.max(...results.map(({ result }) => result.loopP99Ms));
  report.note(`event loop p99 of the simulated people: ${busiest.toFixed(0)} ms`);
  check("edits reach the others within 300 ms (p95)", percentile(all("relayMs"), 95) < 300);
  await cluster.stop();
}

/** What a canvas costs by size, alone on a pod. */
export async function sizes() {
  report.title("Cost by size");
  for (const shapes of [300, 2_000, 10_000, 20_000, 40_000]) {
    const cluster = await Cluster.start(1, { debounceMs: 100, maxDebounceMs: 200 });
    const pod = cluster.pods[0];
    if (!pod) throw new Error("no pod");
    const state = canvasOf(shapes);
    const copies = shapes <= 2_000 ? 100 : 5;
    for (let it = 0; it < copies; it++) {
      cluster.store.documents.set(`c${it}`, { version: 1, state: Buffer.from(state) });
    }
    const before = await pod.stats();
    const clients: Client[] = [];
    const openMs: number[] = [];
    for (let it = 0; it < copies; it++) {
      const start = performance.now();
      const client = new Client(pod.url, `c${it}`);
      await client.synced();
      openMs.push(performance.now() - start);
      clients.push(client);
    }
    const loaded = await pod.stats();
    for (const it of clients.slice(0, 5)) {
      it.nodes.get("n1")?.set("x", 1);
      await it.synced();
      await sleep(400);
    }
    const stored = await pod.stats();
    report.note(
      `${shapes} shapes, ${(state.length / 1e6).toFixed(2)} MB: ` +
        `${((loaded.rssMb - before.rssMb) / copies).toFixed(1)} MB of memory each, ` +
        `opens in ${percentile(openMs, 50).toFixed(0)} ms, ` +
        `snapshot ${percentile(stored.encodeMs, 50).toFixed(0)} ms of CPU ` +
        `and ${percentile(stored.storeMs, 50).toFixed(0)} ms of HTTP`,
    );
    clients.forEach((it) => it.destroy());
    await cluster.stop();
  }
}

/** Replaying the most that the log may hold. */
export async function backlog() {
  report.title("Opening with a full log");
  const cluster = await Cluster.start(1);
  const source = new Y.Doc();
  Y.applyUpdate(source, canvasOf(2_000));
  cluster.store.documents.set("full", {
    version: 1,
    state: Buffer.from(Y.encodeStateAsUpdate(source)),
  });
  const updates: Uint8Array[] = [];
  source.on("update", (it: Uint8Array) => updates.push(it));
  const nodes = source.getMap<Y.Map<unknown>>("nodes");
  for (let it = 0; it < 5_000; it++) nodes.get(`n${it % 2_000}`)?.set("x", it);
  const work = cluster.redis.pipeline();
  for (const it of updates) work.xadd(`${cluster.prefix}:stream:full`, "*", "u", Buffer.from(it));
  await work.exec();
  const start = performance.now();
  const client = new Client(cluster.pods[0]?.url ?? "", "full");
  await client.synced();
  report.note(`5,000 edits in the log: opens in ${(performance.now() - start).toFixed(0)} ms`);
  check("with all of them", client.nodes.get("n1999")?.get("x") === 3_999);
  client.destroy();
  await cluster.stop();
}
