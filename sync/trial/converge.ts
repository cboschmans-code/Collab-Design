/** Do people who edit at the same moment, on different pods and with bad connections, agree? */
import * as Y from "yjs";
import { Client, shape, sleep, until } from "./client.js";
import { Cluster, type PodOptions } from "./cluster.js";
import { check, report } from "./report.js";

const CLIENTS = 3;
const STEPS = 40;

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

function edit(client: Client, random: () => number, step: string) {
  const { document, nodes } = client;
  const ids = [...nodes.keys()].sort();
  const id = ids[Math.floor(random() * ids.length)];
  const node = id === undefined ? undefined : nodes.get(id);
  const text = document.getText("title");
  document.transact(() => {
    const choice = random();
    if (!node || choice < 0.3) nodes.set(step, shape(step, random));
    else if (choice < 0.6) {
      node.set("x", Math.round(random() * 5_000));
      node.set("y", Math.round(random() * 5_000));
    } else if (choice < 0.7) nodes.delete(id ?? "");
    else if (choice < 0.8) node.set("parentId", ids[Math.floor(random() * ids.length)]);
    else if (choice < 0.95) text.insert(Math.floor(random() * (text.length + 1)), step);
    else if (text.length > 0) text.delete(Math.floor(random() * text.length), 1);
  });
}

/** The order of keys may differ between copies, and means nothing. */
function sorted(value: unknown): unknown {
  if (typeof value !== "object" || value === null) return value;
  return Object.entries(value)
    .sort(([a], [b]) => (a < b ? -1 : 1))
    .map(([key, it]) => [key, sorted(it)]);
}

const contentOf = (it: Y.Doc) =>
  JSON.stringify([sorted(it.getMap("nodes").toJSON()), it.getText("title").toJSON()]);

export async function converge(rounds: number, fanOut: PodOptions["fanOut"]) {
  report.title(`Converging, ${rounds} rounds of ${CLIENTS} people on 2 pods (${fanOut} fan-out)`);
  const cluster = await Cluster.start(2, { fanOut, debounceMs: 30, maxDebounceMs: 100 });
  const different: number[] = [];
  const notStored: number[] = [];
  let dropped = 0;
  async function round(seed: number) {
    const random = randomOf(seed);
    const name = `converge-${seed}`;
    const clients = Array.from(
      { length: CLIENTS },
      (_, it) => new Client(cluster.pods[it % 2]?.url ?? "", name),
    );
    await Promise.all(clients.map((it) => it.synced()));
    for (let step = 0; step < STEPS; step++) {
      const client = clients[Math.floor(random() * CLIENTS)] as Client;
      edit(client, random, `${seed}-${step}`);
      if (random() < 0.05) {
        dropped++;
        // What a bad network does. Not disconnect() and then connect(): while the old socket is
        // still closing, connect() does nothing, and the client stays offline for good.
        if (random() < 0.5) client.socket.webSocket?.close();
        else cluster.pods[Math.floor(random() * 2)]?.tell({ type: "drop" });
      }
      if (random() < 0.5) await sleep(random() * 10);
    }
    const agree = () => new Set(clients.map((it) => contentOf(it.document))).size === 1;
    await sleep(120);
    await Promise.all(clients.map((it) => it.synced())).catch(() => undefined);
    await until(agree, "agreement", 3_000).catch(async () => {
      different.push(seed);
      const pods = clients.map((it) => Y.encodeStateVector(it.document).toString());
      const samePod = pods[0] === pods[2];
      const late = await until(agree, "agreement", 20_000).then(
        () => true,
        () => false,
      );
      report.note(
        `round ${seed}: ${samePod ? "the pods differ" : "clients of one pod differ"}, ` +
          `${late ? "agreed later" : "still different after 23 s"}`,
      );
    });
    const expected = contentOf((clients[0] as Client).document);
    for (const it of clients) it.destroy();
    if (contentOf(await cluster.durable(name)) !== expected) notStored.push(seed);
  }
  for (let seed = 0; seed < rounds; seed += 10) {
    await Promise.all(
      Array.from({ length: Math.min(10, rounds - seed) }, (_, it) => round(seed + it)),
    );
  }
  report.note(`${rounds * STEPS} edits, ${dropped} lost connections`);
  check(
    `everyone ends with the same canvas (differs: ${different.join() || "none"})`,
    different.length === 0,
  );
  check(
    `and so do the snapshot and the log (differs: ${notStored.join() || "none"})`,
    notStored.length === 0,
  );
  await cluster.stop();
}
