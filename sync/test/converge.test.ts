import { buildProjection, canvasRoots } from "@collab/canvas-model";
import { afterAll, beforeAll, expect, test, vi } from "vitest";
import * as Y from "yjs";
import type { SyncService } from "../src/service.js";
import { type Client, sleep } from "./support/client.js";
import { World } from "./support/world.js";

const ROUNDS = Number(process.env["CONVERGE_ROUNDS"] ?? 40);
const AT_ONCE = 10;
const PEOPLE = 3;
const STEPS = 40;

let world: World;
let pods: SyncService[];
beforeAll(async () => {
  world = await World.start();
  const config = { SNAPSHOT_DEBOUNCE_MS: "30", SNAPSHOT_MAX_DEBOUNCE_MS: "100" };
  pods = await Promise.all([world.pod({ config }), world.pod({ config })]);
});
afterAll(() => world.end());

/** Repeatable, so that a failure can be looked into. */
function randomOf(seed: number) {
  let state = seed;
  return () => {
    state = (state + 0x6d2b79f5) | 0;
    let it = Math.imul(state ^ (state >>> 15), 1 | state);
    it = (it + Math.imul(it ^ (it >>> 7), 61 | it)) ^ it;
    return ((it ^ (it >>> 14)) >>> 0) / 4_294_967_296;
  };
}

function edit(document: Y.Doc, random: () => number, step: string) {
  const { nodes, pages, pageOrder } = canvasRoots(document);
  const ids = [...nodes.keys()].sort();
  const pick = () => ids[Math.floor(random() * ids.length)];
  const node = nodes.get(pick() ?? "");
  const text = node?.get("text");
  document.transact(() => {
    const choice = random();
    if (!pages.has("p")) {
      pages.set("p", new Y.Map([["name", "Page"]]));
      pageOrder.push(["p"]);
    }
    if (!node || choice < 0.3) {
      const type = random() < 0.5 ? "text" : "frame";
      const place = { x: random(), y: random(), width: 10, height: 10, z: `a${step}` };
      const values = { type, pageId: "p", name: step, parentId: null, ...place };
      const content = type === "text" ? { text: new Y.Text(step) } : {};
      nodes.set(step, new Y.Map(Object.entries({ ...values, ...content })));
    } else if (choice < 0.6) {
      node.set("x", random());
      node.set("y", random());
    } else if (choice < 0.7) nodes.delete(pick() ?? "");
    else if (choice < 0.85) node.set("parentId", pick() ?? null);
    else if (text instanceof Y.Text) {
      if (choice < 0.95) text.insert(Math.floor(random() * (text.length + 1)), step);
      else if (text.length > 0) text.delete(Math.floor(random() * text.length), 1);
    }
  });
}

/** The order of keys may differ between copies, and means nothing. */
function sorted(value: unknown): unknown {
  if (typeof value !== "object" || value === null) return value;
  return Object.entries(value)
    .sort(([a], [b]) => (a < b ? -1 : 1))
    .map(([key, it]) => [key, sorted(it)]);
}

const contentOf = (it: Y.Doc) => JSON.stringify(sorted(canvasRoots(it).nodes.toJSON()));

async function round(seed: number) {
  const random = randomOf(seed);
  const id = world.canvas.add();
  const people = await Promise.all(
    Array.from({ length: PEOPLE }, (_, it) => world.open(pods[it % 2] as SyncService, id)),
  );
  const agreed = async (what: string) => {
    await vi.waitFor(
      () => {
        expect(people.map((it) => it.isSynced())).not.toContain(false);
        const contents = people.map((it) => contentOf(it.document));
        expect(new Set(contents).size, `${what} in round ${seed}`).toBe(1);
      },
      { timeout: 15_000, interval: 50 },
    );
  };
  await agreed("the start");
  for (let step = 0; step < STEPS; step++) {
    const person = people[Math.floor(random() * PEOPLE)] as Client;
    edit(person.document, random, `${seed}-${step}`);
    // What a bad network does.
    if (random() < 0.05) person.socket.webSocket?.close();
    if (random() < 0.5) await sleep(random() * 10);
  }
  await sleep(100);
  await agreed("the canvas");
  const { document } = people[0] as Client;
  await vi.waitFor(
    async () => {
      expect(await world.logLength(id)).toBe(0);
      expect(contentOf(world.canvas.contentOf(id)), `stored in round ${seed}`).toBe(
        contentOf(document),
      );
    },
    { timeout: 10_000, interval: 50 },
  );
  for (const it of people) {
    expect(buildProjection(it.document, id)).toEqual(buildProjection(document, id));
    it.destroy();
  }
}

test(
  `people who edit at the same moment end with the same canvas, ${ROUNDS} times`,
  async () => {
    const seeds = Array.from({ length: ROUNDS }, (_, it) => it);
    const lane = async () => {
      for (let it = seeds.shift(); it !== undefined; it = seeds.shift()) await round(it);
    };
    await Promise.all(Array.from({ length: AT_ONCE }, lane));
  },
  30_000 + ROUNDS * 2_000,
);
