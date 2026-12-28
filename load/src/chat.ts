/**
 * The load test of chat, against the running local stack with two instances of the app. Takes about
 * a minute. It leaves its users, workspaces and messages behind, so use a stack whose data may go.
 * With DEPLOY=1 it replaces an instance of the app meanwhile.
 * USERS, WORKSPACES, CHANNELS, RATE (messages per second) and SECONDS are environment variables.
 */
import { type ChildProcess, execFile, execFileSync, fork } from "node:child_process";
import { once } from "node:events";
import { readFileSync } from "node:fs";
import { cpus } from "node:os";
import { setTimeout as sleep } from "node:timers/promises";
import { fileURLToPath } from "node:url";
import { promisify } from "node:util";
import type { JWK } from "jose";
import type { Measured, Work } from "./people.js";
import { Town } from "./town.js";

const setting = (name: string, value: number) => Number(process.env[name] ?? value);
const USERS = setting("USERS", 2_000);
const WORKSPACES = setting("WORKSPACES", 10);
const CHANNELS = setting("CHANNELS", 200);
const RATE = setting("RATE", 50);
const DEPLOY = process.env["DEPLOY"] === "1";
const COUNT_MS = setting("SECONDS", DEPLOY ? 70 : 25) * 1_000;
/** From the planning assumptions in the shared contracts doc. */
const MOST_DELIVERY_MS = 300;
const MOST_REST_MS = 200;

const UNSENT = `select count(*) from modulith.outbox_record
  where completed_at is null and created_at < now() - interval '5 seconds'`;

const root = fileURLToPath(new URL("../..", import.meta.url));
const town = new Town(`load-${Date.now().toString(36)}`, USERS, WORKSPACES, CHANNELS);
if (CHANNELS % WORKSPACES > 0) throw new Error("CHANNELS must be a multiple of WORKSPACES");

console.log(
  `${USERS} people in ${WORKSPACES} workspaces, ${RATE} messages/s over ${CHANNELS} channels`,
);
sql(town.sql());

const keys = JSON.parse(
  readFileSync(`${root}/deploy/local/secrets/jwt-signing-keys.json`, "utf8"),
) as {
  keys: JWK[];
};
const processes = Math.max(1, Math.min(4, cpus().length - 4));
const crowds = Array.from({ length: processes }, (_, index) => {
  const child = fork(fileURLToPath(new URL("./people.ts", import.meta.url)), {
    execArgv: ["--import", "tsx"],
  });
  const work: Work = {
    url: process.env["URL"] ?? "http://localhost:8000",
    key: keys.keys[0] ?? {},
    run: town.run,
    users: USERS,
    workspaces: WORKSPACES,
    channels: CHANNELS,
    index,
    processes,
    messagesPerSecond: RATE,
    rampMs: 15_000,
    warmUpMs: 5_000,
    countMs: COUNT_MS,
    deploys: DEPLOY,
  };
  child.send(work);
  return child;
});
if (DEPLOY) void deploy();
const all = await Promise.all(crowds.map(measuredBy));
// Before the crowds stop, because the events of the test count, and not those of a mass departure.
const unsent = Number(sql(UNSENT));
for (const it of crowds) it.kill();

const values = (key: "connectMs" | "backMs" | "ackMs" | "deliveryMs" | "badgeMs" | "restMs") =>
  all.flatMap((it) => it[key]);
const total = (key: "delivered" | "events") => all.reduce((sum, it) => sum + it[key], 0);
const viewers = new Map<string, number>();
for (let it = 0; it < USERS; it++) {
  const { open } = town.person(it);
  viewers.set(open, (viewers.get(open) ?? 0) + 1);
}
const sent = all.flatMap((it) => Object.entries(it.sent));
const expected = sent.reduce((sum, [channel, it]) => sum + it * (viewers.get(channel) ?? 0), 0);
const messages = sent.reduce((sum, [, it]) => sum + it, 0);

console.log("times are p50 / p95 / p99 in ms");
console.log(`- a message reaches who has the channel open: ${spread(values("deliveryMs"))}`);
console.log(`- a message is confirmed to its sender: ${spread(values("ackMs"))}`);
console.log(`- a saved message shows in the channel list of others: ${spread(values("badgeMs"))}`);
console.log(`- REST calls: ${spread(values("restMs"))} (${perSecond(values("restMs").length)}/s)`);
console.log(`- connecting: ${spread(values("connectMs"))}`);
if (DEPLOY) {
  const back = values("backMs");
  console.log(`- back after losing the connection: ${spread(back)} (${back.length} times)`);
}
console.log(`- ${perSecond(messages)} messages/s, ${perSecond(total("events"))} events/s received`);
const loop = Math.max(...all.map((it) => it.loopP99Ms));
console.log(`- event loop p99 of the simulated people: ${loop.toFixed(0)} ms`);
const failures = new Map<string, number>();
for (const [what, it] of all.flatMap((one) => Object.entries(one.failures))) {
  failures.set(what, (failures.get(what) ?? 0) + it);
}
for (const [what, it] of failures) console.log(`- ${it} times: ${what}`);

const delivery = percentile(values("deliveryMs"), 95);
const rest = percentile(values("restMs"), 95);
const isFine = [
  check(`messages arrive within ${MOST_DELIVERY_MS} ms (p95)`, delivery < MOST_DELIVERY_MS),
  check(`REST answers within ${MOST_REST_MS} ms (p95)`, rest < MOST_REST_MS),
  // What is missed without a connection, the web app fetches when it is back.
  check(
    `all messages arrive, once (${total("delivered")} of ${expected})`,
    expected > 0 && (DEPLOY || total("delivered") === expected),
  ),
  // Messages go on until the end, so a few are always on their way.
  check(`events reach Kafka in time (${unsent} wait for more than 5 s)`, unsent === 0),
  check("nothing failed", failures.size === 0),
].every(Boolean);
process.exit(isFine ? 0 : 1);

function sql(statements: string): string {
  const psql = ["exec", "-T", "postgres", "psql", "-qAtU", "collab", "-v", "ON_ERROR_STOP=1"];
  return execFileSync("docker", ["compose", ...psql], {
    cwd: root,
    input: statements,
    encoding: "utf8",
  });
}

async function measuredBy(child: ChildProcess): Promise<Measured> {
  for (;;) {
    const [answer] = (await once(child, "message")) as [string | Measured];
    if (typeof answer !== "string") return answer;
  }
}

/** As Kubernetes does it: first a new instance, and only then an old one stops. */
async function deploy() {
  const crowd = crowds[0] as ChildProcess;
  await once(crowd, "message"); // connected
  await once(crowd, "message"); // counting
  const run = promisify(execFile);
  const files = "compose.yaml:deploy/local/load.compose.yaml";
  const options = { cwd: root, env: { ...process.env, COMPOSE_FILE: files } };
  const docker = async (...args: string[]) => (await run("docker", args, options)).stdout.trim();
  const old = (await docker("compose", "ps", "-q", "app")).split("\n");
  const scale = `app=${old.length + 1}`;
  await docker("compose", "up", "-d", "--no-deps", "--no-recreate", "--scale", scale, "app");
  const all = (await docker("compose", "ps", "-q", "app")).split("\n");
  const added = all.find((it) => !old.includes(it)) as string;
  while ((await docker("inspect", "-f", "{{.State.Health.Status}}", added)) !== "healthy") {
    await sleep(500);
  }
  console.log("- the new instance is up");
  await docker("stop", "-t", "45", old[0] as string);
  await docker("rm", old[0] as string);
  console.log("- an old instance is gone");
}

function perSecond(count: number): string {
  return ((count * 1_000) / COUNT_MS).toFixed(0);
}

function percentile(numbers: number[], percent: number): number {
  const sorted = [...numbers].sort((a, b) => a - b);
  return sorted[Math.min(Math.floor((sorted.length * percent) / 100), sorted.length - 1)] ?? NaN;
}

function spread(numbers: number[]): string {
  return [50, 95, 99].map((it) => percentile(numbers, it).toFixed(1)).join(" / ");
}

function check(what: string, holds: boolean): boolean {
  console.log(`- ${holds ? "yes" : "NO "}: ${what}`);
  return holds;
}
