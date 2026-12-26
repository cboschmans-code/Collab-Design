/** A process full of people who chat. */
import { randomUUID } from "node:crypto";
import { monitorEventLoopDelay } from "node:perf_hooks";
import { setTimeout as sleep } from "node:timers/promises";
import { importJWK, type JWK, SignJWT } from "jose";
import { Connection } from "./connection.js";
import { type Person, Town } from "./town.js";

export interface Work {
  url: string;
  key: JWK;
  run: string;
  users: number;
  workspaces: number;
  channels: number;
  /** This process plays every {@link processes}th person, from {@link index} on. */
  index: number;
  processes: number;
  messagesPerSecond: number;
  rampMs: number;
  warmUpMs: number;
  countMs: number;
  /** An instance of the app is replaced meanwhile, so people lose their connection and come back. */
  deploys: boolean;
}

export interface Measured {
  connectMs: number[];
  /** From losing the connection until having another. */
  backMs: number[];
  ackMs: number[];
  deliveryMs: number[];
  badgeMs: number[];
  restMs: number[];
  /** Messages that were confirmed, by channel. */
  sent: Record<string, number>;
  delivered: number;
  events: number;
  failures: Record<string, number>;
  loopP99Ms: number;
}

/** Later than any of this: a message that is still on its way counts as lost. */
const PATIENCE_MS = 5_000;
/** As in the web app. */
const PRESENCE_MS = 25_000;
const READ_DELAY_MS = 2_000;
/** One in 50 messages is for everyone in the workspace. */
const FOR_EVERYONE = 0.02;
const FILLER = " The quick brown fox jumps over the lazy dog, and then it does so once more.";

/** The same clock in every process of this machine. */
const now = () => performance.timeOrigin + performance.now();

process.on("message", (work: Work) => {
  void run(work).then((it) => process.send?.(it));
});

async function run(work: Work): Promise<Measured> {
  const measured: Measured = {
    connectMs: [],
    backMs: [],
    ackMs: [],
    deliveryMs: [],
    badgeMs: [],
    restMs: [],
    sent: {},
    delivered: 0,
    events: 0,
    failures: {},
    loopP99Ms: 0,
  };
  const fail = (what: string) => (measured.failures[what] = (measured.failures[what] ?? 0) + 1);
  let counting = false;
  let ended = false;
  const sending = new Map<string, { at: number; channel: string; counts: boolean }>();
  const town = new Town(work.run, work.users, work.workspaces, work.channels);
  const key = await importJWK(work.key, "ES256");
  const beats = new Map<string, NodeJS.Timeout>();
  const people: { person: Person; connection: Connection }[] = [];

  const mine = Array.from({ length: work.users }, (_, it) => it).filter(
    (it) => it % work.processes === work.index,
  );
  const start = now();
  await Promise.all(
    mine.map(async (index, place) => {
      await sleep((place / mine.length) * work.rampMs);
      try {
        await join(town.person(index));
      } catch (error) {
        fail(`could not connect: ${(error as Error).message}`);
      }
    }),
  );
  process.send?.("connected");
  await sleep(Math.max(0, start + work.rampMs + 3_000 - now()));

  const every = (1_000 * work.processes) / work.messagesPerSecond;
  let next = now() + Math.random() * every;
  const sender = setInterval(() => {
    // By the clock and not per timer, so that a slow moment does not lower the load.
    for (; next <= now(); next += every) chat();
  }, 5);
  await sleep(work.warmUpMs);
  process.send?.("counting");
  const loop = monitorEventLoopDelay({ resolution: 5 });
  loop.enable();
  counting = true;
  await sleep(work.countMs);
  counting = false;
  measured.loopP99Ms = loop.percentile(99) / 1e6;
  await sleep(PATIENCE_MS);
  ended = true;
  clearInterval(sender);
  // The web app sends those again after a restart, with the same id.
  if (!work.deploys) {
    for (const it of sending.values()) if (it.counts) fail("no answer to a message");
  }
  return measured;

  /** As the web app does: at first after a second, and then ever later, but not all together. */
  async function comeBack(person: Person, why: string) {
    if (!work.deploys) return fail(`lost the connection: ${why}`);
    const lost = now();
    for (let tries = 0; !ended; tries++) {
      await sleep(1_000 * 2 ** Math.min(tries, 4) * (1 + Math.random() / 2));
      try {
        await join(person);
        measured.backMs.push(now() - lost);
        return;
      } catch {
        // Not up yet.
      }
    }
    fail("did not come back");
  }

  async function join(person: Person) {
    const token = await new SignJWT({
      sid: randomUUID(),
      name: "Load test",
      ws: { [person.workspace]: "member" },
    })
      .setProtectedHeader({ alg: "ES256", typ: "JWT", kid: work.key.kid ?? "" })
      .setSubject(person.id)
      .setIssuer(`${work.url}/api/v1/auth`)
      .setAudience("collab")
      .setIssuedAt()
      .setExpirationTime("10m")
      .sign(key);
    const read = reader(person, token);
    const began = now();
    const connection = await Connection.open(
      `${work.url.replace("http", "ws")}/ws/chat`,
      work.url,
      token,
      (_, body) => receive(person, body, read),
      (why) => {
        const at = people.findIndex((it) => it.person === person);
        if (at < 0) return; // never came in, which whoever tried will notice
        people.splice(at, 1);
        clearInterval(beats.get(person.id));
        void comeBack(person, why);
      },
    );
    measured.connectMs.push(now() - began);
    connection.subscribe("/user/queue/events");
    connection.subscribe("/user/queue/acks");
    connection.subscribe(`/topic/channels/${person.open}`);
    connection.subscribe(`/topic/workspaces/${person.workspace}/presence`);
    const beat = () =>
      connection.send("/app/presence", { status: person.isReading ? "online" : "away" });
    beat();
    beats.set(person.id, setInterval(beat, PRESENCE_MS));
    people.push({ person, connection });
    // What the web app asks for when it opens.
    const calls = [
      `/workspaces`,
      `/workspaces/${person.workspace}/channels`,
      `/channels/${person.open}`,
      `/channels/${person.open}/messages?limit=50`,
      `/workspaces/${person.workspace}/presence`,
    ];
    await Promise.all(calls.map((it) => rest(token, "GET", it)));
  }

  function chat() {
    const it = people[Math.floor(Math.random() * people.length)];
    if (!it) return;
    const channel = Math.random() < FOR_EVERYONE ? it.person.everyone : it.person.open;
    const clientId = randomUUID();
    const at = now();
    sending.set(clientId, { at, channel, counts: counting });
    const text = `${counting ? "counts" : "warm-up"} ${at}${FILLER}`;
    it.connection.send(`/app/channels/${channel}/messages`, { clientId, text });
  }

  function receive(person: Person, body: string, read: (messageId: string) => void) {
    const event = JSON.parse(body) as {
      type?: string;
      data: { id: string; text: string; messageId: string };
      clientId: string;
      error?: string;
    };
    if (counting) measured.events++;
    if (event.type === "message.created") {
      const [counts, at] = event.data.text.split(" ", 2);
      if (counts === "counts") {
        measured.delivered++;
        measured.deliveryMs.push(now() - Number(at));
      }
      if (person.isReading) read(event.data.id);
    } else if (event.type === "channel.activity") {
      // The id of a message has the time at which it was made.
      const made = parseInt(event.data.messageId.replace("-", "").slice(0, 12), 16);
      if (counting) measured.badgeMs.push(now() - made);
    } else if (event.type === undefined) {
      const it = sending.get(event.clientId);
      sending.delete(event.clientId);
      if (!it?.counts) return;
      if (event.error) {
        fail(`refused a message: ${event.error}`);
      } else {
        measured.ackMs.push(now() - it.at);
        measured.sent[it.channel] = (measured.sent[it.channel] ?? 0) + 1;
      }
    }
  }

  /** Tells the server what was read, a moment after the last message. */
  function reader(person: Person, token: string) {
    let timer: NodeJS.Timeout | undefined;
    return (lastReadMessageId: string) => {
      clearTimeout(timer);
      timer = setTimeout(() => {
        void rest(token, "PUT", `/channels/${person.open}/read`, { lastReadMessageId });
      }, READ_DELAY_MS);
    };
  }

  async function rest(token: string, method: string, path: string, body?: object) {
    const began = now();
    try {
      const response = await fetch(`${work.url}/api/v1${path}`, {
        method,
        headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
        ...(body && { body: JSON.stringify(body) }),
      });
      await response.arrayBuffer();
      if (!response.ok) fail(`${method} answered ${response.status}`);
      else if (counting) measured.restMs.push(now() - began);
    } catch (error) {
      if (!work.deploys) fail(`${method} failed: ${String((error as Error).cause ?? error)}`);
    }
  }
}
