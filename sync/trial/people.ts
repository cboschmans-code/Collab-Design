/** A process full of people who edit, for the load test. */
import { monitorEventLoopDelay } from "node:perf_hooks";
import * as Y from "yjs";
import { Client, sleep } from "./client.js";

export interface Person {
  url: string;
  name: string;
  editor: boolean;
  /** Edits and cursor movements per second. */
  edits: number;
  cursors: number;
}

export interface PeopleResult {
  relayMs: number[];
  confirmMs: number[];
  cursorMs: number[];
  openMs: number[];
  loopP99Ms: number;
}

/** The same clock in every process of this machine. */
const now = () => performance.timeOrigin + performance.now();
const sample = (list: number[], value: number) => {
  if (list.length < 200_000) list.push(value);
};

process.on("message", (it: { people: Person[]; spreadMs: number }) => {
  void run(it.people, it.spreadMs);
});

async function run(people: Person[], spreadMs: number) {
  const result: PeopleResult = {
    relayMs: [],
    confirmMs: [],
    cursorMs: [],
    openMs: [],
    loopP99Ms: 0,
  };
  let measuring = false;
  const clients: { client: Client; person: Person }[] = [];
  for (const person of people) {
    const start = now();
    const client = new Client(person.url, person.name, person.editor ? "ada:EDIT" : "ada:VIEW");
    clients.push({ client, person });
    client.provider.on("synced", () => sample(result.openMs, now() - start));
    client.document.getMap<number>("sent").observe((event) => {
      if (!measuring || event.transaction.local) return;
      for (const key of event.keysChanged) {
        sample(result.relayMs, now() - (event.target.get(key) ?? NaN));
      }
    });
    client.provider.awareness?.on(
      "change",
      ({ added, updated }: { added: number[]; updated: number[] }, origin: unknown) => {
        if (!measuring || origin === "local") return;
        for (const id of [...added, ...updated]) {
          const at = client.provider.awareness?.getStates().get(id)?.["at"] as number | undefined;
          if (at !== undefined) sample(result.cursorMs, now() - at);
        }
      },
    );
    await sleep(8);
  }
  await Promise.all(clients.map(({ client }) => client.synced()));

  for (const { client, person } of clients) {
    const key = String(client.document.clientID);
    if (person.edits > 0) {
      let confirming: number | undefined;
      client.provider.on("unsyncedChanges", ({ number }: { number: number }) => {
        if (number > 0 || confirming === undefined) return;
        if (measuring) sample(result.confirmMs, now() - confirming);
        confirming = undefined;
      });
      // Not everyone starts together, or all snapshots would come at the same moment.
      every(Math.random() * spreadMs, 1_000 / person.edits, () => {
        confirming ??= now();
        client.document.transact(() => {
          const node = client.nodes.get(`n${Math.floor(Math.random() * client.nodes.size)}`);
          (node as Y.Map<unknown> | undefined)?.set("x", Math.round(Math.random() * 5_000));
          (node as Y.Map<unknown> | undefined)?.set("y", Math.round(Math.random() * 5_000));
          client.document.getMap("sent").set(key, now());
        });
      });
    }
    if (person.cursors > 0) {
      every(0, 1_000 / person.cursors, () => {
        client.provider.awareness?.setLocalState({
          user: { id: key, name: "Ada Lovelace", color: "#4f39f6" },
          cursor: { pageId: "page-1", x: Math.random() * 5_000, y: Math.random() * 5_000 },
          selection: ["n1"],
          viewport: { pageId: "page-1", x: 0, y: 0, zoom: 1 },
          drag: null,
          at: now(),
        });
      });
    }
  }
  process.send?.("editing");
  await sleep(spreadMs + 3_000);
  const loop = monitorEventLoopDelay({ resolution: 5 });
  loop.enable();
  measuring = true;
  await sleep(12_000);
  measuring = false;
  result.loopP99Ms = loop.percentile(99) / 1e6;
  process.send?.(result);
}

function every(delay: number, ms: number, what: () => void) {
  setTimeout(() => setInterval(what, ms), delay + Math.random() * ms);
}
