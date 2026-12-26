/** Does Hocuspocus let us log an edit before it is applied, and what do clients notice? */
import { Client, sleep, until } from "./client.js";
import { Cluster, type PodOptions } from "./cluster.js";
import { check, report } from "./report.js";

export async function hooks(fanOut: PodOptions["fanOut"]) {
  report.title(`Hooks, tokens and closing (${fanOut} fan-out)`);
  const cluster = await Cluster.start(2, { fanOut, debounceMs: 100, maxDebounceMs: 400 });
  const [first, second] = cluster.pods;
  if (!first || !second) throw new Error("no pods");
  const open: Client[] = [];
  const join = async (url: string, name: string, token?: string) => {
    const client = new Client(url, name, token);
    open.push(client);
    await until(() => client.provider.isSynced, "first sync");
    return client;
  };
  const logLength = (name: string) => cluster.redis.xlen(`${cluster.prefix}:stream:${name}`);

  {
    const [ada, near, far] = await Promise.all([
      join(first.url, "slow"),
      join(first.url, "slow"),
      join(second.url, "slow"),
    ]);
    first.tell({ type: "log", delayMs: 300 });
    await sleep(20);
    ada.mark("edit");
    await sleep(200);
    check(
      "nobody sees an edit, and it is not confirmed, before it is logged",
      !near.marks().has("edit") && !far.marks().has("edit") && !ada.acknowledged.has("edit"),
    );
    await until(() => near.marks().has("edit") && far.marks().has("edit"), "relay");
    await ada.synced();
    check("after that everyone sees it", ada.acknowledged.has("edit"));
    const order: string[] = [];
    near.document.getArray<number>("order").observe((it) => {
      for (const d of it.changes.delta) order.push(...((d.insert as number[]) ?? []).map(String));
    });
    first.tell({ type: "log", delayMs: 5 });
    for (let it = 0; it < 50; it++) ada.document.getArray("order").push([it]);
    await until(() => near.document.getArray("order").length === 50, "50 edits");
    check("edits of one person stay in order", order.join() === [...Array(50).keys()].join());
    first.tell({ type: "log" });
  }
  for (const closeSocket of [false, true]) {
    if (closeSocket) first.tell({ type: "close-with-code" });
    const name = `broken ${closeSocket}`;
    const [ada, grace] = await Promise.all([join(first.url, name), join(second.url, name)]);
    first.tell({ type: "log", broken: true });
    await sleep(20);
    ada.mark("kept");
    await sleep(400);
    check(
      "an edit that cannot be logged is neither relayed nor confirmed",
      !grace.marks().has("kept") && !ada.acknowledged.has("kept") && ada.marks().has("kept"),
    );
    first.tell({ type: "log" });
    const recovered = await until(() => grace.marks().has("kept"), "recovery", 2_000).then(
      () => true,
      () => false,
    );
    if (closeSocket) check("it arrives by itself when the pod closed the socket", recovered);
    else report.note(`it arrives by itself when the hook only throws: ${recovered}`);
  }
  {
    const [viewer, grace] = await Promise.all([
      join(first.url, "viewer", "ada:VIEW"),
      join(first.url, "viewer"),
    ]);
    viewer.mark("forbidden");
    await sleep(200);
    check(
      "edits of a viewer are dropped, and never logged",
      !grace.marks().has("forbidden") && (await logLength("viewer")) === 0,
    );
    const editor = await join(first.url, "downgraded");
    const other = await join(first.url, "downgraded");
    editor.mark("before");
    await editor.synced();
    first.tell({ type: "read-only" });
    await sleep(20);
    editor.mark("after");
    await sleep(200);
    check(
      "an editor can be made a viewer while connected",
      other.marks().has("before") && !other.marks().has("after"),
    );
  }
  {
    const ada = await join(second.url, "tokens", `ada:EDIT:${Date.now() + 400}`);
    ada.token = `ada:EDIT:${Date.now() + 900}`;
    await ada.provider.sendToken();
    await sleep(500);
    second.tell({ type: "expire" });
    await sleep(100);
    check("a client can send a new token on the open connection", ada.closes.length === 0);
    ada.token = `ada:EDIT:${Date.now() + 2_000}`;
    second.tell({ type: "ask-tokens" });
    await sleep(600);
    second.tell({ type: "expire" });
    await sleep(100);
    check("the server can ask for a new token", ada.closes.length === 0);
    ada.token = "ada:VIEW";
    await ada.provider.sendToken();
    ada.mark("viewer now");
    await sleep(100);
    check("a new token can change the access", !ada.acknowledged.has("viewer now"));
  }
  for (const withCode of [false, true]) {
    if (withCode) second.tell({ type: "close-with-code" });
    const ada = await join(second.url, `expired ${withCode}`, `ada:EDIT:${Date.now() + 200}`);
    await sleep(250);
    second.tell({ type: "expire" });
    await until(() => ada.closes.length > 0, "close");
    await sleep(300);
    const seen = ada.closes.map((it) => `${it.code} "${it.reason}"`).join(", ");
    report.note(`${withCode ? "socket.close(4401)" : "connection.close(4401)"} arrives as ${seen}`);
    if (ada.refusals.length) report.note(`then refused with "${ada.refusals[0]}"`);
    if (withCode) {
      check(
        "a close code reaches the client",
        ada.closes.some((it) => it.code === 4401),
      );
    }
  }
  {
    const ada = await join(first.url, "large");
    ada.document.getMap("large").set("text", "x".repeat(1_200_000));
    await until(() => ada.closes.length > 0, "too large").catch(() => undefined);
    await sleep(1_000);
    report.note(
      `a message over 1 MB: closed ${ada.closes.length} time(s) in a second, with ${ada.closes[0]?.code}`,
    );
  }
  for (const it of open) it.destroy();
  await cluster.stop();
}
