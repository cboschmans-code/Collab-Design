import { createStore as createDatabase, del, set, values } from "idb-keyval";
import { createStore } from "zustand/vanilla";
import type { Ack, ChatSocket } from "@/shared/realtime";
import { measure } from "@/shared/telemetry";

export interface OutboxMessage {
  /** Made once. The server saves a message with the same one only once, however often we send it. */
  clientId: string;
  channelId: string;
  threadRootId?: string;
  text: string;
  assetIds?: string[];
  createdAt: string;
  state: "waiting" | "sending" | "failed";
  error?: string;
}

const ACK_MS = 10_000;
/** Just under what the server accepts of one person: 5 per second. */
const PAUSE_MS = 220;

interface Storage {
  load(): Promise<OutboxMessage[]>;
  save(message: OutboxMessage): Promise<void>;
  remove(clientId: string): Promise<void>;
}

/** In the browser's database, apart per person. Each message has its own row: tabs share them. */
export function outboxStorage(userId: string): Storage {
  const database = createDatabase(`collab-outbox-${userId}`, "messages");
  return {
    load: () => values<OutboxMessage>(database),
    save: (message) => set(message.clientId, message, database),
    remove: (clientId) => del(clientId, database),
  };
}

/** Messages on their way to the server. They survive a lost connection and a reload. */
export class Outbox {
  readonly store = createStore<{ messages: OutboxMessage[] }>(() => ({ messages: [] }));

  readonly #socket: Pick<ChatSocket, "send" | "on" | "status">;
  readonly #storage: Storage;
  readonly #onSent: (message: OutboxMessage, id: string, createdAt: string) => void;
  readonly #timers = new Map<string, ReturnType<typeof setTimeout>>();
  readonly #sentAt = new Map<string, number>();
  #pump: ReturnType<typeof setTimeout> | undefined;
  #lastSend = 0;
  #stop: (() => void)[] = [];

  constructor(
    socket: Pick<ChatSocket, "send" | "on" | "status">,
    storage: Storage,
    onSent: (message: OutboxMessage, id: string, createdAt: string) => void,
  ) {
    this.#socket = socket;
    this.#storage = storage;
    this.#onSent = onSent;
  }

  async start(): Promise<void> {
    this.#stop = [
      this.#socket.on("ack", (ack) => this.#acked(ack)),
      this.#socket.status.subscribe(({ online }) => (online ? this.#next() : this.#cutOff())),
    ];
    const saved = await this.#storage.load().catch(() => []);
    this.store.setState(({ messages }) => {
      const known = new Set(messages.map((it) => it.clientId));
      const restored = saved
        .filter((it) => !known.has(it.clientId))
        .map((it) => (it.state === "sending" ? { ...it, state: "waiting" as const } : it));
      return { messages: [...restored, ...messages].sort(byClientId) };
    });
    this.#next();
  }

  stop() {
    for (const stop of this.#stop) stop();
    for (const timer of this.#timers.values()) clearTimeout(timer);
    this.#timers.clear();
    clearTimeout(this.#pump);
    this.#pump = undefined;
  }

  add(
    message: Pick<OutboxMessage, "clientId" | "channelId" | "threadRootId" | "text" | "assetIds">,
  ) {
    const added: OutboxMessage = {
      ...message,
      createdAt: new Date().toISOString(),
      state: "waiting",
    };
    this.store.setState(({ messages }) => ({ messages: [...messages, added] }));
    this.#save(added);
    this.#next();
  }

  retry(clientId: string) {
    this.#change(clientId, "waiting");
    this.#next();
  }

  /** The message itself came back, perhaps before its ack or instead of it. */
  arrived(clientId: string) {
    this.#measure(clientId);
    this.remove(clientId);
  }

  remove(clientId: string) {
    clearTimeout(this.#timers.get(clientId));
    this.#timers.delete(clientId);
    this.store.setState(({ messages }) => ({
      messages: messages.filter((it) => it.clientId !== clientId),
    }));
    this.#storage.remove(clientId).catch(() => undefined);
  }

  /** Forgets everything, for when the user signs out. */
  async clear(): Promise<void> {
    this.stop();
    const { messages } = this.store.getState();
    this.store.setState({ messages: [] });
    await Promise.allSettled(messages.map((it) => this.#storage.remove(it.clientId)));
  }

  /** Sends what waits, one at a time and in order. */
  #next() {
    if (this.#pump || !this.#socket.status.getState().online) return;
    const message = this.store.getState().messages.find((it) => it.state === "waiting");
    if (!message) return;
    this.#pump = setTimeout(
      () => {
        this.#pump = undefined;
        this.#send(message.clientId);
        this.#next();
      },
      Math.max(0, this.#lastSend + PAUSE_MS - Date.now()),
    );
  }

  #send(clientId: string) {
    const message = this.store.getState().messages.find((it) => it.clientId === clientId);
    if (message?.state !== "waiting") return;
    const { channelId, threadRootId, text, assetIds } = message;
    this.#lastSend = Date.now();
    const sent = this.#socket.send(`/app/channels/${channelId}/messages`, {
      clientId,
      text,
      ...(threadRootId && { threadRootId }),
      ...(assetIds && { assetIds }),
    });
    if (!sent) return; // goes out after the reconnect
    this.#change(clientId, "sending");
    this.#sentAt.set(clientId, Date.now());
    clearTimeout(this.#timers.get(clientId));
    this.#timers.set(
      clientId,
      setTimeout(() => {
        this.#measure(clientId, "TIMEOUT");
        this.#change(clientId, "failed", "TIMEOUT");
      }, ACK_MS),
    );
  }

  #acked(ack: Ack) {
    const message = this.store.getState().messages.find((it) => it.clientId === ack.clientId);
    if (!message) return; // sent by another tab
    clearTimeout(this.#timers.get(ack.clientId));
    this.#measure(ack.clientId, ack.error);
    if (ack.error === undefined) {
      this.#onSent(message, ack.messageId, ack.createdAt);
      this.remove(ack.clientId);
    } else if (ack.error === "RATE_LIMITED") {
      this.#change(ack.clientId, "waiting");
      this.#lastSend = Date.now() + 1_000;
      this.#next();
    } else {
      this.#change(ack.clientId, "failed", ack.error);
    }
  }

  #measure(clientId: string, outcome?: string) {
    const sentAt = this.#sentAt.get(clientId);
    if (sentAt === undefined) return;
    this.#sentAt.delete(clientId);
    measure({ name: "chat send", ms: Date.now() - sentAt, ...(outcome && { outcome }) });
  }

  /** What was not acknowledged may not have arrived: send it again. */
  #cutOff() {
    clearTimeout(this.#pump);
    this.#pump = undefined;
    this.#sentAt.clear();
    for (const it of this.store.getState().messages) {
      clearTimeout(this.#timers.get(it.clientId));
      if (it.state === "sending") this.#change(it.clientId, "waiting");
    }
  }

  #change(clientId: string, state: OutboxMessage["state"], error?: string) {
    let changed: OutboxMessage | undefined;
    this.store.setState(({ messages }) => ({
      messages: messages.map((it) => {
        if (it.clientId !== clientId) return it;
        const { error: _, ...rest } = it;
        changed = { ...rest, state, ...(error && { error }) };
        return changed;
      }),
    }));
    if (changed) this.#save(changed);
  }

  /** Without a database (a private window), messages still go out, but do not survive a reload. */
  #save(message: OutboxMessage) {
    this.#storage.save(message).catch(() => undefined);
  }
}

/** Client ids sort by time. */
function byClientId(a: OutboxMessage, b: OutboxMessage): number {
  return a.clientId < b.clientId ? -1 : 1;
}
