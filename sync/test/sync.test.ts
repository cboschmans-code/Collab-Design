import { randomUUID } from "node:crypto";
import { afterAll, beforeAll, expect, test, vi } from "vitest";
import type { SyncService } from "../src/service.js";
import { Client, marksOf, sleep } from "./support/client.js";
import { RedisCable, World } from "./support/world.js";

let world: World;
let first: SyncService;
let second: SyncService;
beforeAll(async () => {
  world = await World.start();
  const intervals = { tokenCheckMs: 100, recheckMs: 200 };
  [first, second] = await Promise.all([world.pod({ intervals }), world.pod({ intervals })]);
});
afterAll(() => world.end());

const eventually = (check: () => unknown) => vi.waitFor(check, { timeout: 8_000, interval: 20 });
const synced = (...clients: Client[]) =>
  eventually(() => expect(clients.map((it) => it.isSynced())).not.toContain(false));

test("passes edits on to other pods, and stores them", async () => {
  const id = world.canvas.add();
  const ada = await world.open(first, id);
  const grace = await world.open(second, id);
  await synced(ada, grace);

  ada.draw();
  ada.mark("from ada");
  grace.mark("from grace");
  await eventually(() => {
    expect(ada.marks()).toEqual(["from ada", "from grace"]);
    expect(grace.marks()).toEqual(["from ada", "from grace"]);
  });

  await eventually(async () => {
    expect(marksOf(world.canvas.contentOf(id))).toEqual(["from ada", "from grace"]);
    expect(await world.logLength(id)).toBe(0);
  });
  const { projection, meta } = world.canvas.get(id);
  expect(projection?.pages[0]?.layers).toMatchObject([{ id: "n1", name: "Box" }]);
  expect(meta?.yjsVersion).toMatch(/^13\./);
  await eventually(() => {
    expect(ada.received("saved").length).toBeGreaterThan(0);
    expect(grace.received("saved").length).toBeGreaterThan(0);
  });
  expect(ada.received("server.info")).toMatchObject([{ protocolVersion: 1, snapshotVersion: 0 }]);

  const late = await world.open(first, id);
  await eventually(() => expect(late.marks()).toEqual(["from ada", "from grace"]));
});

test("names everyone who edited, also on another pod", async () => {
  const pod = await world.pod({ config: { SNAPSHOT_DEBOUNCE_MS: "1000" } });
  const id = world.canvas.add();
  const ada = await world.open(first, id);
  const grace = await world.open(pod, id);
  await synced(ada, grace);

  grace.mark("1");
  await eventually(() => expect(ada.marks()).toEqual(["1"]));
  ada.mark("2");

  await eventually(() => expect(world.canvas.get(id).version).toBe(1));
  const editors = world.canvas.get(id).meta?.editorIds;
  expect(editors?.toSorted()).toEqual([ada.userId, grace.userId].toSorted());
});

test("does not take edits of viewers", async () => {
  const id = world.canvas.add();
  const ada = await world.open(first, id);
  const viewer = await world.open(first, id, "VIEW");
  await synced(ada, viewer);

  viewer.mark("not allowed");
  ada.mark("allowed");
  await eventually(() => expect(world.canvas.get(id).version).toBe(1));

  await eventually(() => expect(viewer.marks()).toContain("allowed"));
  expect(ada.marks()).toEqual(["allowed"]);
  expect(marksOf(world.canvas.contentOf(id))).toEqual(["allowed"]);
});

test("refuses whoever may not come in, with a code that says why", async () => {
  const { canvas } = world;
  const user = randomUUID();
  const open = canvas.add({ [user]: "EDIT" });
  const deleted = canvas.add({ [user]: "EDIT" });
  canvas.get(deleted).deleted = true;
  const off = canvas.add({ [user]: "EDIT" });
  canvas.get(off).collaborationEnabled = false;
  const token = await canvas.tokenFor(user);

  const refused = async (id: string, with_: string) => {
    const client = world.connect(first, id, with_);
    await eventually(() => expect(client.closes.length).toBeGreaterThan(0));
    expect(client.provider.isSynced).toBe(false);
    client.destroy();
    return client.closes[0];
  };
  expect(await refused(open, "nonsense")).toBe(4401);
  expect(await refused(open, await canvas.tokenFor(user, { seconds: -60 }))).toBe(4401);
  expect(await refused(open, await canvas.tokenFor(user, { issuer: "https://evil" }))).toBe(4401);
  expect(await refused(open, await canvas.tokenFor("svc:canvas-sync"))).toBe(4401);
  expect(await refused(open, await canvas.tokenFor(randomUUID()))).toBe(4403);
  expect(await refused(deleted, token)).toBe(4404);
  expect(await refused(open.toUpperCase(), token)).toBe(4404);
  expect(await refused(off, token)).toBe(4409);
});

test("asks for a new token before the old one expires", async () => {
  const user = randomUUID();
  const id = world.canvas.add({ [user]: "EDIT" });
  let asked = 0;
  const client = world.connect(first, id, () =>
    world.canvas.tokenFor(user, { seconds: asked++ === 0 ? 5 : 600 }),
  );
  await synced(client);

  await eventually(() => expect(asked).toBe(2));
  await sleep(300);
  expect(asked).toBe(2);
  expect(client.closes).toEqual([]);
});

test("ends a connection when the new token is not valid", async () => {
  const user = randomUUID();
  const id = world.canvas.add({ [user]: "EDIT" });
  let asked = 0;
  const client = world.connect(first, id, () =>
    world.canvas.tokenFor(asked++ === 0 ? user : randomUUID(), { seconds: 5 }),
  );

  await eventually(() => expect(client.closes[0]).toBe(4401));
});

test("puts out who loses access, and only them", async () => {
  const id = world.canvas.add();
  const ada = await world.open(first, id);
  const grace = await world.open(first, id);
  await synced(ada, grace);

  world.canvas.get(id).access.delete(ada.userId);
  await world.tell("canvas:permissions-changed", { documentId: id, userIds: [ada.userId] });

  await eventually(() => expect(ada.closes[0]).toBe(4403));
  expect(grace.closes).toEqual([]);
});

test("follows changes from editing to viewing and back", async () => {
  const id = world.canvas.add();
  const ada = await world.open(first, id);
  await synced(ada);
  const change = async (access: "EDIT" | "VIEW") => {
    world.canvas.get(id).access.set(ada.userId, access);
    await world.tell("canvas:permissions-changed", { documentId: id, userIds: null });
    await eventually(() => expect(ada.received("access.changed").at(-1)).toEqual({ access }));
  };

  await change("VIEW");
  ada.mark("while viewing");
  await sleep(300);
  expect(await world.logLength(id)).toBe(0);
  expect(world.canvas.get(id).version).toBe(0);

  await change("EDIT");
  ada.mark("while editing");
  await eventually(() => {
    expect(marksOf(world.canvas.contentOf(id))).toEqual(["while editing", "while viewing"]);
  });
});

test("checks again when someone leaves a workspace, also after Canvas was away", async () => {
  const id = world.canvas.add();
  const ada = await world.open(first, id);
  await synced(ada);
  const { access, workspaceId } = world.canvas.get(id);

  access.delete(ada.userId);
  world.canvas.down = true;
  await world.tell("auth:access-changed", { userId: ada.userId, workspaceId });
  await sleep(1_500);
  expect(ada.closes).toEqual([]);
  world.canvas.down = false;

  await eventually(() => expect(ada.closes[0]).toBe(4403));
});

test("lets nobody stay when the workspace is deleted", async () => {
  const id = world.canvas.add();
  const other = world.canvas.add();
  const [ada, grace, elsewhere] = await Promise.all([
    world.open(first, id),
    world.open(first, id),
    world.open(first, other),
  ]);
  await synced(ada, grace, elsewhere);
  const { access, workspaceId } = world.canvas.get(id);

  access.clear();
  await world.tell("auth:access-changed", { userId: null, workspaceId });

  await eventually(() => {
    expect(ada.closes[0]).toBe(4403);
    expect(grace.closes[0]).toBe(4403);
  });
  expect(elsewhere.closes).toEqual([]);
});

test("stores and closes everything when collaboration is turned off", async () => {
  const pod = await world.pod({ config: { SNAPSHOT_DEBOUNCE_MS: "60000" } });
  const id = world.canvas.add();
  const other = world.canvas.add();
  const ada = await world.open(pod, id);
  const elsewhere = await world.open(pod, other);
  await synced(ada, elsewhere);
  ada.mark("last");
  await synced(ada);

  const document = world.canvas.get(id);
  document.collaborationEnabled = false;
  const { workspaceId } = document;
  await world.tell("canvas:collab-flag-changed", { workspaceId, enabled: false });

  await eventually(() => expect(ada.closes[0]).toBe(4409));
  expect(marksOf(world.canvas.contentOf(id))).toEqual(["last"]);
  expect(elsewhere.closes).toEqual([]);
});

test("closes a deleted document and drops its log", async () => {
  const pod = await world.pod({ config: { SNAPSHOT_DEBOUNCE_MS: "60000" } });
  const id = world.canvas.add();
  const ada = await world.open(pod, id);
  await synced(ada);
  ada.mark("gone");
  await eventually(async () => expect(await world.logLength(id)).toBeGreaterThan(0));

  world.canvas.get(id).deleted = true;
  await world.tell("canvas:document-events", {
    type: "document.deleted",
    documentId: id,
    data: {},
  });

  await eventually(() => expect(ada.closes[0]).toBe(4404));
  await eventually(async () => expect(await world.logLength(id)).toBe(0));
});

test("passes on what Canvas has to say", async () => {
  const id = world.canvas.add();
  const ada = await world.open(first, id);
  await synced(ada);

  const data = { title: "Roadmap" };
  await world.tell("canvas:document-events", { type: "document.renamed", documentId: id, data });

  await eventually(() => expect(ada.received("document.renamed")).toEqual([data]));
});

test("gives a seat to a limited number of editors and viewers", async () => {
  const config = { MAX_EDITORS: "1", MAX_VIEWERS: "1" };
  const [here, there] = await Promise.all([world.pod({ config }), world.pod({ config })]);
  const id = world.canvas.add();
  const ada = await world.open(here, id);
  await synced(ada);

  const grace = await world.open(there, id);
  await eventually(() => expect(grace.received("limit.editors")).toEqual([{ max: 1 }]));
  grace.mark("no seat");
  await sleep(200);
  expect(ada.marks()).toEqual([]);

  const third = await world.open(here, id, "VIEW");
  await eventually(() => expect(third.refusals[0]).toBe("limit.viewers"));
  await eventually(() => expect(third.closes[0]).toBe(4403));
  third.destroy();

  ada.destroy();
  await eventually(async () => {
    await world.tell("canvas:permissions-changed", { documentId: id, userIds: null });
    expect(grace.received("access.changed").at(-1)).toEqual({ access: "EDIT" });
  });
});

test("shows cursors on other pods, under the name of who moves them", async () => {
  const id = world.canvas.add();
  const ada = await world.open(first, id, "EDIT", "Ada");
  const grace = await world.open(second, id, "VIEW", "Grace");
  await synced(ada, grace);
  const nameSeenBy = (watcher: Client, of: Client) =>
    watcher.provider.awareness?.getStates().get(of.document.clientID)?.["user"] as unknown;

  ada.provider.awareness?.setLocalState({ user: { id: "x", name: "The boss", color: "#fff" } });
  grace.provider.awareness?.setLocalState({ cursor: { pageId: "p", x: 1, y: 1 } });

  await eventually(() => {
    expect(nameSeenBy(grace, ada)).toEqual({ id: ada.userId, name: "Ada", color: "#fff" });
    expect(nameSeenBy(ada, grace)).toEqual({ id: grace.userId, name: "Grace" });
  });

  // Whoever comes later sees them too, and nobody renames or removes someone else.
  const late = await world.open(first, id, "EDIT", "Late");
  await eventually(() => expect(nameSeenBy(late, grace)).toMatchObject({ name: "Grace" }));
  late.provider.awareness?.setLocalState({ cursor: null });
  await sleep(200);
  expect(nameSeenBy(late, ada)).toMatchObject({ name: "Ada" });

  ada.destroy();
  await eventually(() => expect(nameSeenBy(grace, ada)).toBeUndefined());
});

test("stores at once when a client asks", async () => {
  const pod = await world.pod({ config: { SNAPSHOT_DEBOUNCE_MS: "60000" } });
  const id = world.canvas.add();
  const ada = await world.open(pod, id);
  await synced(ada);

  ada.mark("before the export");
  ada.provider.sendStateless(JSON.stringify({ type: "flush" }));

  await eventually(() => expect(ada.received("saved").length).toBeGreaterThan(0));
  expect(marksOf(world.canvas.contentOf(id))).toEqual(["before the export"]);

  // Also when there is nothing new.
  const count = ada.received("saved").length;
  ada.provider.sendStateless(JSON.stringify({ type: "flush" }));
  await eventually(() => expect(ada.received("saved")).toHaveLength(count + 1));
  expect(world.canvas.get(id).version).toBe(1);

  // With an id, the client can tell the answer from other snapshots.
  ada.provider.sendStateless(JSON.stringify({ type: "flush", data: { flushId: "f1" } }));
  await eventually(() =>
    expect(ada.received("saved").at(-1)).toMatchObject({ flushId: "f1", snapshotVersion: 1 }),
  );
});

test("stores at once when the log gets long", async () => {
  const config = { SNAPSHOT_DEBOUNCE_MS: "60000", STREAM_FORCE_ENTRIES: "5" };
  const pod = await world.pod({ config });
  const id = world.canvas.add();
  const ada = await world.open(pod, id);
  await synced(ada);

  for (let it = 0; it < 8; it++) {
    ada.mark(String(it));
    await synced(ada);
  }

  await eventually(() => expect(world.canvas.get(id).version).toBeGreaterThan(0));
});

test("opening a canvas makes no new version", async () => {
  const id = world.canvas.add();
  const ada = await world.open(first, id);
  await synced(ada);
  ada.mark("deleted");
  ada.document.getMap("marks").delete("deleted");
  ada.mark("kept");
  await eventually(() => expect(marksOf(world.canvas.contentOf(id))).toEqual(["kept"]));
  await synced(ada);
  await sleep(300);
  const { version } = world.canvas.get(id);

  ada.socket.webSocket?.close();
  await eventually(() => expect(ada.closes.length).toBeGreaterThan(0));
  await synced(ada);
  await sleep(300);

  expect(await world.logLength(id)).toBe(0);
  expect(world.canvas.get(id).version).toBe(version);
});

test("merges what someone else stored in the meantime", async () => {
  const id = world.canvas.add();
  const ada = await world.open(first, id);
  await synced(ada);
  const offline = new Client(1, id, "");
  offline.mark("single user");
  const { encodeStateAsUpdate } = await import("yjs");
  Object.assign(world.canvas.get(id), {
    version: 7,
    state: Buffer.from(encodeStateAsUpdate(offline.document)),
  });
  offline.destroy();

  ada.mark("together");

  await eventually(() => {
    expect(world.canvas.get(id).version).toBe(8);
    expect(marksOf(world.canvas.contentOf(id))).toEqual(["single user", "together"]);
    expect(ada.marks()).toEqual(["single user", "together"]);
  });
});

test("goes on while Canvas is away, and keeps the document until it is stored", async () => {
  const pod = await world.pod();
  const id = world.canvas.add();
  const ada = await world.open(pod, id);
  const grace = await world.open(pod, id);
  await synced(ada, grace);

  world.canvas.down = true;
  ada.mark("meanwhile");
  await eventually(() => expect(grace.marks()).toEqual(["meanwhile"]));
  await synced(ada);
  ada.destroy();
  grace.destroy();
  await sleep(500);
  world.canvas.down = false;

  await eventually(() => {
    expect(marksOf(world.canvas.contentOf(id))).toEqual(["meanwhile"]);
  });
  await eventually(async () => expect(await world.logLength(id)).toBe(0));
});

test("confirms nothing while Redis is away, and loses nothing", async () => {
  const cable = await RedisCable.lay();
  const pod = await world.pod({ redis: cable.address });
  const id = world.canvas.add();
  const ada = await world.open(pod, id);
  const grace = await world.open(second, id);
  await synced(ada, grace);
  ada.mark("before");
  await synced(ada);

  cable.cut();
  ada.mark("during");
  await eventually(() => expect(ada.closes[0]).toBe(1013));
  expect(ada.received("readonly.redis")).toHaveLength(1);
  expect((await fetch(`http://127.0.0.1:${pod.port}/readyz`)).status).toBe(503);
  expect((await fetch(`http://127.0.0.1:${pod.port}/healthz`)).status).toBe(200);
  grace.mark("elsewhere");
  await sleep(300);
  expect([...ada.confirmed]).toEqual(["before"]);
  cable.repair();

  await eventually(() => {
    expect(ada.marks()).toEqual(["before", "during", "elsewhere"]);
    expect(grace.marks()).toEqual(["before", "during", "elsewhere"]);
    expect([...ada.confirmed]).toEqual(["before", "during"]);
  });
  ada.destroy();
  await sleep(300);
  cable.remove();
});

test("stores what is in memory when Redis has lost the log", async () => {
  const pod = await world.pod({ config: { SNAPSHOT_DEBOUNCE_MS: "1000" } });
  const id = world.canvas.add();
  const ada = await world.open(pod, id);
  await synced(ada);
  ada.mark("only in memory");
  await synced(ada);

  await world.redis.del(`collab:canvas:stream:${id}`);

  await eventually(() => {
    expect(marksOf(world.canvas.contentOf(id))).toEqual(["only in memory"]);
  });
});

test("opens a document with a broken entry in its log", async () => {
  const id = world.canvas.add();
  const writer = await world.open(first, id);
  await synced(writer);
  writer.mark("fine");
  await eventually(() => expect(world.canvas.get(id).version).toBe(1));
  writer.destroy();
  await world.redis.xadd(`collab:canvas:stream:${id}`, "*", "u", "broken", "e", writer.userId);

  const reader = await world.open(second, id);

  await eventually(() => expect(reader.marks()).toEqual(["fine"]));
  await eventually(async () => expect(await world.logLength(id)).toBe(0));
});

test("stores what a crashed pod left behind", async () => {
  const redis = { ...(await RedisCable.lay()).address, db: 1 };
  const { Redis } = await import("ioredis");
  const direct = new Redis(redis);
  const { Doc, encodeStateAsUpdate } = await import("yjs");
  const left = new Doc();
  left.getMap("marks").set("left behind", true);
  const add = (id: string) =>
    direct.xadd(
      `collab:canvas:stream:${id}`,
      "1-1",
      "u",
      Buffer.from(encodeStateAsUpdate(left)),
      "e",
      randomUUID(),
    );
  const id = world.canvas.add();
  const unknown = randomUUID();
  await add(id);
  await add(unknown);

  await world.pod({ redis, intervals: { rescueMs: 200 } });

  await eventually(async () => {
    expect(marksOf(world.canvas.contentOf(id))).toEqual(["left behind"]);
    expect(await direct.xlen(`collab:canvas:stream:${id}`)).toBe(0);
    expect(await direct.exists(`collab:canvas:stream:${unknown}`)).toBe(0);
  });
  direct.disconnect();
});

test("stores everything before it stops, and sends people elsewhere", async () => {
  const pod = await world.pod({ config: { SNAPSHOT_DEBOUNCE_MS: "60000" } });
  const id = world.canvas.add();
  const ada = await world.open(pod, id);
  await synced(ada);
  ada.mark("last words");
  await synced(ada);

  await pod.stop();

  await eventually(() => expect(ada.closes[0]).toBe(1012));
  expect(marksOf(world.canvas.contentOf(id))).toEqual(["last words"]);
  expect(await world.logLength(id)).toBe(0);
});
