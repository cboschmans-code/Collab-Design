import { beforeEach, expect, test, vi } from "vitest";
import { createStore } from "zustand/vanilla";
import { Outbox, outboxStorage } from "@/features/chat/model/outbox";
import type { Ack } from "@/shared/realtime";
import { CHANNEL } from "./samples";

const measure = vi.hoisted(() => vi.fn());
vi.mock("@/shared/telemetry", () => ({ measure }));

class FakeSocket {
  status = createStore(() => ({ online: true }));
  sent: { clientId: string; text: string }[] = [];
  ack: (ack: Ack) => void = () => undefined;
  send = (_: string, body: object) => {
    if (this.status.getState().online) this.sent.push(body as (typeof this.sent)[number]);
    return this.status.getState().online;
  };
  on = (signal: string, listener: (it: never) => void) => {
    if (signal === "ack") this.ack = listener as (ack: Ack) => void;
    return () => undefined;
  };
  ids = () => this.sent.map((it) => it.clientId);
}

let socket: FakeSocket;
let users = 0;
let user: string;
let done: string[];

async function open() {
  const outbox = new Outbox(socket, outboxStorage(user), (it, id) => done.push(`${it.text}=${id}`));
  await outbox.start();
  return outbox;
}
const add = (outbox: Outbox, clientId: string) =>
  outbox.add({ clientId, channelId: CHANNEL, text: `text ${clientId}` });
const states = (outbox: Outbox) =>
  outbox.store.getState().messages.map((it) => `${it.clientId} ${it.state}`);

beforeEach(() => {
  // Not setImmediate: the fake database runs on it.
  vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout", "Date"] });
  socket = new FakeSocket();
  user = `user-${++users}`;
  done = [];
  measure.mockClear();
});

test("sends in order, not too fast, and lets go after the ack", async () => {
  const outbox = await open();
  for (const it of ["1", "2", "3"]) add(outbox, it);
  vi.advanceTimersByTime(1);
  expect(socket.ids()).toEqual(["1"]);
  vi.advanceTimersByTime(1_000);
  expect(socket.ids()).toEqual(["1", "2", "3"]);
  socket.ack({ clientId: "1", messageId: "m1", createdAt: "" });
  expect(done).toEqual(["text 1=m1"]);
  expect(states(outbox)).toEqual(["2 sending", "3 sending"]);
});

test("after a lost connection, sends the same message again with the same id", async () => {
  const outbox = await open();
  add(outbox, "1");
  vi.advanceTimersByTime(300);
  socket.status.setState({ online: false });
  add(outbox, "2");
  vi.advanceTimersByTime(60_000);
  expect(states(outbox)).toEqual(["1 waiting", "2 waiting"]);
  socket.status.setState({ online: true });
  vi.advanceTimersByTime(1_000);
  expect(socket.ids()).toEqual(["1", "1", "2"]);
});

test("fails without an ack or with an error, and retries with the same id", async () => {
  const outbox = await open();
  add(outbox, "1");
  vi.advanceTimersByTime(10_500);
  expect(outbox.store.getState().messages).toMatchObject([{ state: "failed", error: "TIMEOUT" }]);
  outbox.retry("1");
  vi.advanceTimersByTime(300);
  socket.ack({ clientId: "1", error: "CHANNEL_ARCHIVED" });
  expect(outbox.store.getState().messages).toMatchObject([{ error: "CHANNEL_ARCHIVED" }]);
  expect(socket.ids()).toEqual(["1", "1"]);
  outbox.remove("1");
  expect(states(outbox)).toEqual([]);
});

test("measures each message once, whether the ack or the message comes back first", async () => {
  const outbox = await open();
  add(outbox, "1");
  vi.advanceTimersByTime(40);
  outbox.arrived("1");
  expect(states(outbox)).toEqual([]);
  expect(measure.mock.calls).toEqual([[{ name: "chat send", ms: 40 }]]);
  socket.ack({ clientId: "1", messageId: "m1", createdAt: "" });
  expect(measure).toHaveBeenCalledTimes(1);

  add(outbox, "2");
  vi.advanceTimersByTime(300);
  socket.ack({ clientId: "2", messageId: "m2", createdAt: "" });
  outbox.arrived("2");
  expect(measure).toHaveBeenCalledTimes(2);

  outbox.arrived("from another tab");
  expect(measure).toHaveBeenCalledTimes(2);
});

test("waits a moment when it was too fast", async () => {
  const outbox = await open();
  add(outbox, "1");
  vi.advanceTimersByTime(300);
  socket.ack({ clientId: "1", error: "RATE_LIMITED" });
  vi.advanceTimersByTime(500);
  expect(socket.sent).toHaveLength(1);
  vi.advanceTimersByTime(1_000);
  expect(socket.sent).toHaveLength(2);
});

test("survives a reload, for the same person only", async () => {
  socket.status.setState({ online: false });
  const before = await open();
  add(before, "1");
  add(before, "2");
  await vi.waitFor(async () => expect(await outboxStorage(user).load()).toHaveLength(2));
  before.stop();

  socket.status.setState({ online: true });
  const after = await open();
  vi.advanceTimersByTime(1_000);
  expect(socket.ids()).toEqual(["1", "2"]);

  await after.clear();
  expect(await outboxStorage(user).load()).toEqual([]);
  user = "someone-else";
  expect(states(await open())).toEqual([]);
});
