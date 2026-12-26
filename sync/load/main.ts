/**
 * The load test: real sync pods with many canvases open, and one busy one. Takes about a minute, and
 * needs Docker and Linux. `pnpm --filter @collab/sync load`, with DOCUMENTS, EDITORS, VIEWERS, PODS
 * and SECONDS as environment variables.
 */
import {
  createNode,
  ensurePage,
  FIRST_PAGE,
  initDocument,
  type NewNode,
} from "@collab/canvas-model";
import { type ChildProcess, fork } from "node:child_process";
import { randomUUID } from "node:crypto";
import { once } from "node:events";
import { readFileSync } from "node:fs";
import { cpus } from "node:os";
import { setTimeout as sleep } from "node:timers/promises";
import { fileURLToPath } from "node:url";
import { GenericContainer, Wait } from "testcontainers";
import * as Y from "yjs";
import { FakeCanvas } from "../test/support/canvas.js";
import { Metrics } from "../test/support/metrics.js";
import type { Measured, Person, Work } from "./people.js";

const setting = (name: string, value: number) => Number(process.env[name] ?? value);
const DOCUMENTS = setting("DOCUMENTS", 500);
const EDITORS = setting("EDITORS", 25);
const VIEWERS = setting("VIEWERS", 0);
const PODS = setting("PODS", 2);
const COUNT_MS = setting("SECONDS", 15) * 1_000;
/** Until every canvas has reached its longest wait for a snapshot. */
const WARM_UP_MS = 33_000;
/** From RFC-0001. */
const MOST_RELAY_MS = 300;
const MOST_UNSAVED_S = 60;

const children: ChildProcess[] = [];
const redis = await new GenericContainer("redis:8.12.2")
  .withCommand(["redis-server", "--appendonly", "yes", "--appendfsync", "everysec"])
  .withExposedPorts(6379)
  .withWaitStrategy(Wait.forLogMessage(/Ready to accept connections/))
  .start();
const canvas = await FakeCanvas.start();
try {
  process.exitCode = (await load()) ? 0 : 1;
} finally {
  for (const it of children) it.kill("SIGKILL");
  canvas.stop();
  await redis.stop();
}
process.exit();

async function load(): Promise<boolean> {
  console.log(
    `${DOCUMENTS} canvases on ${PODS} pods, ${EDITORS} editors and ${VIEWERS} viewers on the busiest`,
  );
  const pods = await Promise.all(Array.from({ length: PODS }, startPod));
  const people = await everyone(pods.map((it) => it.port));
  const processes = Math.min(4, Math.max(1, cpus().length - PODS - 2));
  const crowds = Array.from({ length: processes }, (_, index) => {
    const child = start("./people.ts", {}, "--max-old-space-size=4000");
    const mine = people.filter((_, it) => it % processes === index);
    child.send({ people: mine, warmUpMs: WARM_UP_MS, countMs: COUNT_MS } satisfies Work);
    return child;
  });
  await Promise.all(crowds.map((it) => once(it, "message")));
  const answers = crowds.map(async (it) => ((await once(it, "message")) as [Measured])[0]);
  await sleep(WARM_UP_MS);
  const cpuBefore = pods.map((it) => cpuSeconds(it.pid));
  let oldest = 0;
  const watch = setInterval(() => {
    for (const pod of pods) {
      void Metrics.of(pod).then((it) => {
        oldest = Math.max(oldest, it.value("sync_oldest_unsnapshotted_seconds") ?? 0);
      });
    }
  }, 2_000);
  const measured = await Promise.all(answers);
  clearInterval(watch);
  const cpuAfter = pods.map((it) => cpuSeconds(it.pid));

  const all = (key: "relayMs" | "confirmMs" | "cursorMs" | "openMs") =>
    measured.flatMap((it) => it[key]);
  console.log(`${people.length} connections; times are p50 / p95 / p99 in ms`);
  console.log(`- an edit reaches the others: ${spread(all("relayMs"))}`);
  console.log(`- an edit is confirmed: ${spread(all("confirmMs"))}`);
  console.log(`- a cursor reaches the others: ${spread(all("cursorMs"))}`);
  console.log(`- opening a canvas, all at once: ${spread(all("openMs"))}`);
  for (const [index, pod] of pods.entries()) {
    const it = await Metrics.of(pod);
    const cpu = (((cpuAfter[index] ?? 0) - (cpuBefore[index] ?? 0)) / COUNT_MS) * 100_000;
    const ready = await (await fetch(`http://127.0.0.1:${pod.port}/readyz`)).text();
    const mean = (name: string, ...labels: string[]) =>
      (1_000 * (it.value(`${name}_sum`, ...labels) ?? NaN)) /
      (it.value(`${name}_count`, ...labels) ?? NaN);
    console.log(
      `- pod ${index + 1}: CPU ${cpu.toFixed(0)}% of a core, ${memoryMb(pod.pid).toFixed(0)} MB, ` +
        `${it.value("sync_documents_loaded")} documents, ready: ${ready.replaceAll("\n", ", ")}; ` +
        `${it.value("sync_snapshot_seconds_count")} snapshots of ` +
        `${mean("sync_snapshot_seconds").toFixed(0)} ms, ` +
        `${it.value("sync_snapshot_conflicts_total") ?? 0} conflicts, ` +
        `${it.value("sync_snapshot_failures_total") ?? 0} failures; ` +
        `log ${mean("sync_redis_seconds", 'op="append"').toFixed(1)} ms; ` +
        `probe p95 up to ${1_000 * (it.percentile("sync_relay_latency_seconds", 95) ?? NaN)} ms`,
    );
  }
  const loop = Math.max(...measured.map((it) => it.loopP99Ms));
  console.log(`- event loop p99 of the simulated people: ${loop.toFixed(0)} ms`);
  const closes = measured.flatMap((it) => it.closes);
  return [
    check(`edits reach the others within ${MOST_RELAY_MS} ms (p95)`, () => {
      return percentile(all("relayMs"), 95) < MOST_RELAY_MS;
    }),
    check(`every edit is in a snapshot within ${MOST_UNSAVED_S} s (${oldest.toFixed(0)} s)`, () => {
      return oldest < MOST_UNSAVED_S;
    }),
    check(`nobody loses the connection (${closes.length} did)`, () => closes.length === 0),
  ].every(Boolean);
}

/** The busy canvas, and two people on each of the others. They get any pod, as at an ingress. */
async function everyone(ports: number[]): Promise<Person[]> {
  const people: Person[] = [];
  let next = 0;
  const add = async (documentId: string, edits: number, cursors: number) => {
    const userId = randomUUID();
    canvas.get(documentId).access.set(userId, edits < 0 ? "VIEW" : "EDIT");
    const token = await canvas.tokenFor(userId, { seconds: 3_600 });
    const pod = documentId === busy ? next++ : Math.floor(Math.random() * ports.length);
    people.push({ port: ports[pod % ports.length] ?? 0, documentId, token, edits, cursors });
  };
  const busy = seed(canvasOf(2_000));
  for (let it = 0; it < EDITORS; it++) await add(busy, 1, 20);
  // Someone who looks on moves the mouse too, but less.
  for (let it = 0; it < VIEWERS; it++) await add(busy, -1, 2);
  const small = canvasOf(300);
  for (let it = 1; it < DOCUMENTS; it++) {
    const id = seed(small);
    await add(id, 0.5, 5);
    await add(id, 0, 1);
  }
  return people;
}

function seed(state: Buffer): string {
  const id = canvas.add();
  Object.assign(canvas.get(id), { state, version: 1 });
  return id;
}

/** Drawn with the helpers of the editor, so that the projection has as much work as in real life. */
function canvasOf(shapes: number): Buffer {
  const doc = new Y.Doc();
  initDocument(doc);
  ensurePage(doc);
  doc.transact(() => {
    for (let it = 0; it < shapes; it++) {
      const place = { x: (it % 50) * 200, y: Math.floor(it / 50) * 150, width: 120, height: 80 };
      const base = { pageId: FIRST_PAGE, parentId: null, ...place };
      const kind = it % 3 === 0 ? { type: "text", text: `Note ${it}` } : { type: "rect" };
      createNode(doc, { ...base, ...kind, style: { fill: "#4f39f6" } } as NewNode);
    }
  });
  return Buffer.from(Y.encodeStateAsUpdate(doc));
}

async function startPod() {
  const config = {
    SNAPSHOT_DEBOUNCE_MS: "10000",
    SNAPSHOT_MAX_DEBOUNCE_MS: "30000",
    MAX_EDITORS: String(Math.max(EDITORS, 25)),
    LOG_LEVEL: "error",
  };
  const address = { host: redis.getHost(), port: redis.getMappedPort(6379) };
  const options = { config, intervals: { probeMs: 1_000 }, redis: address };
  const env = { POD: JSON.stringify({ canvasUrl: canvas.url, options }) };
  // As much memory as in the image. The simulated people get more: they have to keep up.
  const child = start("../test/support/pod.ts", env, "--max-old-space-size=1700");
  const [{ port }] = (await once(child, "message")) as [{ port: number }];
  return { port, pid: child.pid ?? 0 };
}

function start(file: string, env: NodeJS.ProcessEnv = {}, ...node: string[]): ChildProcess {
  const child = fork(fileURLToPath(new URL(file, import.meta.url)), {
    env: { ...process.env, ...env },
    execArgv: ["--import", "tsx", ...node],
    stdio: ["ignore", "inherit", "inherit", "ipc"],
  });
  children.push(child);
  return child;
}

/** The kernel counts in hundredths of a second. */
function cpuSeconds(pid: number): number {
  const fields = readFileSync(`/proc/${pid}/stat`, "utf8").split(") ")[1]?.split(" ") ?? [];
  return (Number(fields[11]) + Number(fields[12])) / 100;
}

function memoryMb(pid: number): number {
  const status = readFileSync(`/proc/${pid}/status`, "utf8");
  return Number(/VmRSS:\s+(\d+)/.exec(status)?.[1]) / 1_024;
}

function percentile(values: number[], percent: number): number {
  const sorted = [...values].sort((a, b) => a - b);
  return sorted[Math.min(Math.floor((sorted.length * percent) / 100), sorted.length - 1)] ?? NaN;
}

function spread(values: number[]): string {
  return [50, 95, 99].map((it) => percentile(values, it).toFixed(1)).join(" / ");
}

function check(what: string, holds: () => boolean): boolean {
  const result = holds();
  console.log(`- ${result ? "yes" : "NO "}: ${what}`);
  return result;
}
