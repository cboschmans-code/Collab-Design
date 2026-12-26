import { afterAll, beforeAll, expect, test, vi } from "vitest";
import * as Y from "yjs";
import { type Client, marksOf, sleep } from "./support/client.js";
import { World } from "./support/world.js";

/** More with CRASH_ROUNDS=100, such as every night. */
const ROUNDS = Number(process.env["CRASH_ROUNDS"] ?? 12);
const LANES = 4;

let world: World;
beforeAll(async () => {
  world = await World.start();
});
afterAll(() => world.end());

const synced = (...clients: Client[]) =>
  vi.waitFor(() => expect(clients.map((it) => it.isSynced())).not.toContain(false), {
    timeout: 10_000,
    interval: 10,
  });

/** What is left without any pod: the snapshot and the log. */
async function durable(documentId: string): Promise<Set<string>> {
  // Not the other way round: what leaves the log is in the snapshot.
  const entries = await world.redis.xrangeBuffer(`collab:canvas:stream:${documentId}`, "-", "+");
  const document = world.canvas.contentOf(documentId);
  for (const [, fields] of entries) if (fields[1]) Y.applyUpdate(document, fields[1]);
  return new Set(marksOf(document));
}

async function round(survivor: { port: number }): Promise<{ confirmed: number; lost: string[] }> {
  // Snapshots all the time, so that some kills hit one halfway, or between storing and trimming.
  const config = { SNAPSHOT_DEBOUNCE_MS: "20", SNAPSHOT_MAX_DEBOUNCE_MS: "60" };
  const victim = await world.process({ config });
  const id = world.canvas.add();
  const ada = await world.open(victim, id);
  const grace = await world.open(survivor, id);
  await synced(ada, grace);
  const writing = [ada, grace].map((client, person) => {
    let edits = 0;
    return setInterval(() => client.mark(`${person}-${edits++}`), 3);
  });
  await sleep(100 + Math.random() * 300);
  victim.kill();
  // Gone at the same moment: a client that stays would send what is missing again.
  writing.forEach(clearInterval);
  const confirmed = [...ada.confirmed, ...grace.confirmed];
  ada.destroy();
  grace.destroy();
  const left = await durable(id);

  const late = await world.open(survivor, id);
  await synced(late);
  const seen = new Set(late.marks());
  late.destroy();
  return {
    confirmed: confirmed.length,
    lost: confirmed.filter((it) => !left.has(it) || !seen.has(it)),
  };
}

test(
  `loses no confirmed edit when a pod is killed, ${ROUNDS} times`,
  async () => {
    const survivor = await world.process({
      config: { SNAPSHOT_DEBOUNCE_MS: "20", SNAPSHOT_MAX_DEBOUNCE_MS: "60" },
    });
    let confirmed = 0;
    let rounds = 0;
    const lane = async () => {
      while (rounds++ < ROUNDS) {
        const outcome = await round(survivor);
        expect(outcome.lost).toEqual([]);
        confirmed += outcome.confirmed;
      }
    };
    await Promise.all(Array.from({ length: LANES }, lane));
    expect(confirmed).toBeGreaterThan(ROUNDS * 10);
  },
  30_000 + ROUNDS * 5_000,
);

test("stores what a killed pod left, when the document is open elsewhere", async () => {
  const victim = await world.process({ config: { SNAPSHOT_DEBOUNCE_MS: "60000" } });
  const survivor = await world.pod({ intervals: { sweepMs: 200, unsavedMs: 300 } });
  const id = world.canvas.add();
  const ada = await world.open(victim, id);
  const grace = await world.open(survivor, id);
  await synced(ada, grace);
  ada.mark("last words");
  await synced(ada);

  victim.kill();
  ada.destroy();

  await vi.waitFor(() => expect(marksOf(world.canvas.contentOf(id))).toEqual(["last words"]), {
    timeout: 5_000,
  });
});
