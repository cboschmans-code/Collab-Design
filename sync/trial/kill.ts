/** Is every confirmed edit still there after a pod is killed in the middle of editing? */
import { execSync } from "node:child_process";
import { Client, sleep, until } from "./client.js";
import { Cluster, type PodOptions } from "./cluster.js";
import { check, report } from "./report.js";

const LANES = 4;

export async function kill(rounds: number, options: Partial<PodOptions>) {
  report.title(
    `Killing a pod, ${rounds} times (${options.fanOut} fan-out${options.log === false ? ", without the log" : ""})`,
  );
  let confirmed = 0;
  let lost = 0;
  let missingAfterwards = 0;
  let snapshots = 0;
  async function lane(count: number) {
    // Snapshots every moment, so that some kills hit one halfway, or between storing and trimming.
    const cluster = await Cluster.start(2, { debounceMs: 20, maxDebounceMs: 60, ...options });
    for (let round = 0; round < count; round++) {
      const name = `kill-${round}`;
      const [victim, survivor] = cluster.pods.slice(-2);
      if (!victim || !survivor) throw new Error("no pods");
      const ada = new Client(victim.url, name);
      const grace = new Client(survivor.url, name);
      await Promise.all([ada.synced(), grace.synced()]);
      const writing = [ada, grace].map((client, person) => {
        let edits = 0;
        return setInterval(() => client.mark(`${person}-${edits++}`), 3);
      });
      await sleep(60 + Math.random() * 300);
      victim.kill();
      // Gone at the same moment: a client that stays would send what is missing again.
      writing.forEach(clearInterval);
      const acknowledged = [...ada.acknowledged, ...grace.acknowledged];
      ada.destroy();
      grace.destroy();
      const left = new Set((await cluster.durable(name)).getMap("marks").keys());
      confirmed += acknowledged.length;
      lost += acknowledged.filter((it) => !left.has(it)).length;
      snapshots += cluster.store.documents.get(name)?.version ?? 0;

      const late = new Client((await cluster.addPod()).url, name);
      await late.synced();
      const seen = late.marks();
      missingAfterwards += acknowledged.filter((it) => !seen.has(it)).length;
      late.destroy();
    }
    await cluster.stop();
  }
  await Promise.all(Array.from({ length: LANES }, () => lane(Math.ceil(rounds / LANES))));
  report.note(`${confirmed} confirmed edits, ${snapshots} snapshots`);
  if (options.log === false) {
    check("without the log, the test notices lost edits", lost > 0);
    report.note(`${lost} edits lost`);
  } else {
    check(`no confirmed edit is lost (${lost} lost)`, lost === 0);
    check("whoever opens the canvas next sees them all", missingAfterwards === 0);
  }
}

/** What a crash leaves in the log: does anyone put it in a snapshot? */
export async function orphans(fanOut: PodOptions["fanOut"]) {
  report.title(`After a crash (${fanOut} fan-out)`);
  const cluster = await Cluster.start(2, {
    fanOut,
    debounceMs: 300,
    maxDebounceMs: 600,
    sweepMs: 1_000,
  });
  const [victim, survivor] = cluster.pods;
  if (!victim || !survivor) throw new Error("no pods");
  const ada = new Client(victim.url, "orphan");
  const watching = new Client(survivor.url, "orphan");
  await Promise.all([ada.synced(), watching.synced()]);
  ada.mark("last words");
  await ada.synced();
  await until(() => watching.marks().has("last words"), "relay");
  victim.kill();
  ada.destroy();
  await sleep(2_000);
  const stored = () => (cluster.store.documents.get("orphan")?.version ?? 0) > 0;
  check("a pod that has the canvas open stores what the killed one left in the log", stored());
  watching.destroy();

  const [, , again] = [...cluster.pods, await cluster.addPod()];
  if (!again) throw new Error("no pod");
  const grace = new Client(survivor.url, "closed");
  await grace.synced();
  grace.mark("last words");
  await grace.synced();
  survivor.kill();
  grace.destroy();
  const next = new Client(again.url, "closed");
  await next.synced();
  check("whoever opens a canvas after a crash sees the last edits", next.marks().has("last words"));
  await sleep(1_000);
  const version = cluster.store.documents.get("closed")?.version ?? 0;
  check("and opening it stores them", version > 0);
  next.destroy();
  await cluster.stop();
}

/** Does someone who opens a canvas at the moment a pod stores it get the last edit? */
export async function join(options: Partial<PodOptions>) {
  report.title(`Opening while storing, ${options.loadFirst} first (${options.fanOut} fan-out)`);
  const cluster = await Cluster.start(2, { debounceMs: 5, maxDebounceMs: 10, ...options });
  const [first, second] = cluster.pods;
  if (!first || !second) throw new Error("no pods");
  let opened = 0;
  let incomplete = 0;
  const lane = async (name: string) => {
    const ada = new Client(first.url, name);
    await ada.synced();
    const end = performance.now() + 12_000;
    for (let edit = 0; performance.now() < end; edit++) {
      // One edit and then silence: with more edits, a later snapshot would repair the gap.
      ada.mark(String(edit));
      await sleep(Math.random() * 15);
      const visitor = new Client(second.url, name);
      await visitor.synced();
      await sleep(60);
      opened++;
      if (!visitor.marks().has(String(edit))) incomplete++;
      visitor.destroy();
      await sleep(40);
    }
    ada.destroy();
  };
  await Promise.all(Array.from({ length: 8 }, (_, it) => lane(`join-${it}`)));
  await cluster.stop();
  const what = `${incomplete} of ${opened} people missed the last edit`;
  if (options.loadFirst === "snapshot") report.note(what);
  else check(what, incomplete === 0);
}

/** Redis goes away and comes back, by the commands in TRIAL_REDIS_STOP and TRIAL_REDIS_START. */
export async function redisDown(fanOut: PodOptions["fanOut"]) {
  report.title(`Redis goes down (${fanOut} fan-out)`);
  const [stop, start] = [process.env["TRIAL_REDIS_STOP"], process.env["TRIAL_REDIS_START"]];
  if (!stop || !start) throw new Error("Set TRIAL_REDIS_STOP and TRIAL_REDIS_START");
  const cluster = await Cluster.start(2, { fanOut });
  cluster.redis.on("error", () => undefined);
  const people = cluster.pods.map((it) => new Client(it.url, "down"));
  const [ada, grace] = people;
  if (!ada || !grace) throw new Error("nobody");
  for (const it of cluster.pods) it.tell({ type: "close-with-code" });
  await Promise.all(people.map((it) => it.synced()));
  let edits = 0;
  const writing = setInterval(() => people.forEach((it, who) => it.mark(`${who}-${edits++}`)), 10);
  await sleep(1_000);
  execSync(stop, { stdio: "ignore" });
  await sleep(300);
  const confirmed = ada.acknowledged.size + grace.acknowledged.size;
  await sleep(2_000);
  check(
    "nothing is confirmed while Redis is down",
    ada.acknowledged.size + grace.acknowledged.size === confirmed,
  );
  report.note(`in 2 s the clients were closed ${ada.closes.length + grace.closes.length} times`);
  execSync(start, { stdio: "ignore" });
  await sleep(1_000);
  clearInterval(writing);
  await Promise.all(people.map((it) => it.synced()));
  const both = () => ada.marks().size === edits && grace.marks().size === edits;
  const recovered = await until(both, "recovery", 15_000).then(
    () => true,
    () => false,
  );
  check(`everyone has all ${edits} edits once Redis is back`, recovered);
  const kept = (await cluster.durable("down")).getMap("marks").size;
  check("and so do the snapshot and the log", kept === edits);
  people.forEach((it) => it.destroy());
  await cluster.stop();
}
