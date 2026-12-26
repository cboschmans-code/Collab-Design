/** A process full of people who edit, for the load test. */
import { monitorEventLoopDelay } from "node:perf_hooks";
import * as Y from "yjs";
import { Client, sleep } from "../test/support/client.js";

export interface Person {
  port: number;
  documentId: string;
  token: string;
  /** Edits and cursor movements per second. */
  edits: number;
  cursors: number;
}

export interface Work {
  people: Person[];
  /** Everyone starts to edit somewhere in this time, and then it starts to count. */
  warmUpMs: number;
  countMs: number;
}

export interface Measured {
  relayMs: number[];
  confirmMs: number[];
  cursorMs: number[];
  openMs: number[];
  closes: number[];
  loopP99Ms: number;
}

/** The same clock in every process of this machine. */
const now = () => performance.timeOrigin + performance.now();
const pick = (count: number) => Math.floor(Math.random() * count);

process.on("message", (work: Work) => {
  void run(work).then((it) => process.send?.(it));
});

async function run({ people, warmUpMs, countMs }: Work): Promise<Measured> {
  const measured: Measured = {
    relayMs: [],
    confirmMs: [],
    cursorMs: [],
    openMs: [],
    closes: [],
    loopP99Ms: 0,
  };
  let counting = false;
  const clients = [];
  for (const person of people) {
    const start = now();
    const client = new Client(person.port, person.documentId, person.token);
    clients.push({ client, person });
    client.provider.on("synced", () => measured.openMs.push(now() - start));
    client.document.getMap<number>("sent").observe((event) => {
      if (!counting || event.transaction.local) return;
      for (const it of event.keysChanged) {
        measured.relayMs.push(now() - (event.target.get(it) ?? NaN));
      }
    });
    client.provider.awareness?.on(
      "change",
      ({ added, updated }: { added: number[]; updated: number[] }, origin: unknown) => {
        if (!counting || origin === "local") return;
        for (const id of [...added, ...updated]) {
          const at = client.provider.awareness?.getStates().get(id)?.["at"] as number | undefined;
          if (at !== undefined) measured.cursorMs.push(now() - at);
        }
      },
    );
    await sleep(8);
  }
  while (clients.some(({ client }) => !client.isSynced())) await sleep(20);
  for (const it of clients) edit(it.client, it.person);

  process.send?.("editing");
  await sleep(warmUpMs);
  const loop = monitorEventLoopDelay({ resolution: 5 });
  loop.enable();
  counting = true;
  await sleep(countMs);
  counting = false;
  measured.loopP99Ms = loop.percentile(99) / 1e6;
  measured.closes = clients.flatMap(({ client }) => client.closes);
  return measured;

  function edit(client: Client, person: Person) {
    const key = String(client.document.clientID);
    const nodes = client.document.getMap<Y.Map<unknown>>("nodes");
    const ids = [...nodes.keys()];
    if (person.edits > 0) {
      let confirming: number | undefined;
      client.provider.on("unsyncedChanges", ({ number }: { number: number }) => {
        if (number > 0 || confirming === undefined) return;
        if (counting) measured.confirmMs.push(now() - confirming);
        confirming = undefined;
      });
      // Not everyone starts together, or all snapshots would come at the same moment.
      every(Math.random() * warmUpMs, 1_000 / person.edits, () => {
        confirming ??= now();
        client.document.transact(() => {
          const node = nodes.get(ids[pick(ids.length)] ?? "");
          node?.set("x", pick(5_000));
          node?.set("y", pick(5_000));
          client.document.getMap("sent").set(key, now());
        });
      });
    }
    every(0, 1_000 / person.cursors, () => {
      client.provider.awareness?.setLocalState({
        user: { id: key, name: "Ada Lovelace", color: "#4f39f6" },
        cursor: { pageId: "page-1", x: pick(5_000), y: pick(5_000) },
        selection: ids.slice(0, 1),
        viewport: { pageId: "page-1", x: 0, y: 0, zoom: 1 },
        drag: null,
        at: now(),
      });
    });
  }
}

function every(delay: number, ms: number, what: () => void) {
  setTimeout(() => setInterval(what, ms), delay + Math.random() * ms);
}
