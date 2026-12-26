import { Client, ReconnectionTimeMode, type StompSubscription } from "@stomp/stompjs";
import { createStore } from "zustand/vanilla";
import type { AuthSession } from "../auth";
import { measure } from "../telemetry";
import type { Ack, LiveEvent } from "./events";

interface Signals {
  event: LiveEvent;
  ack: Ack;
  /** Connected again: whatever happened in the meantime was missed. */
  reconnected: undefined;
  /** The server refused one of the topics, without saying which. All of them are dropped. */
  refused: undefined;
}

type Listener<K extends keyof Signals> = (payload: Signals[K]) => void;

interface Topic {
  watchers: number;
  subscription?: StompSubscription;
}

const HIDDEN_MS = 10 * 60_000;
const FIRST_RETRY_MS = 1_000;
const MAX_RETRY_MS = 30_000;

/** The live connection of this tab. Comes back by itself, with the same topics. */
export class ChatSocket {
  readonly status = createStore<{ online: boolean }>(() => ({ online: false }));

  readonly #client: Client;
  readonly #session: AuthSession;
  readonly #topics = new Map<string, Topic>();
  readonly #listeners: { [K in keyof Signals]: Set<Listener<K>> } = {
    event: new Set(),
    ack: new Set(),
    reconnected: new Set(),
    refused: new Set(),
  };
  #failures = 0;
  #connectedBefore = false;
  /** When the connection got lost, or null while there is one or we want none. */
  #lostAt: number | null = null;
  #usedToken: string | undefined;
  #tokenRefused = false;
  #hidden: ReturnType<typeof setTimeout> | undefined;
  #stopListening: (() => void) | undefined;

  constructor(url: string, session: AuthSession) {
    this.#session = session;
    this.#client = new Client({
      brokerURL: url,
      heartbeatIncoming: 10_000,
      heartbeatOutgoing: 10_000,
      connectionTimeout: 15_000,
      reconnectDelay: FIRST_RETRY_MS,
      maxReconnectDelay: MAX_RETRY_MS,
      reconnectTimeMode: ReconnectionTimeMode.EXPONENTIAL,
      beforeConnect: () => this.#prepare(),
      onConnect: () => this.#connected(),
      onStompError: (frame) => this.#refused(frame.headers["message"]),
      onWebSocketClose: (event: CloseEvent) => this.#closed(event),
    });
  }

  start() {
    const onVisibility = () => {
      clearTimeout(this.#hidden);
      if (document.visibilityState === "visible") this.#client.activate();
      else this.#hidden = setTimeout(() => void this.#client.deactivate(), HIDDEN_MS);
    };
    const onFocus = () => this.#client.activate();
    document.addEventListener("visibilitychange", onVisibility);
    window.addEventListener("focus", onFocus);
    // A connection ends with its token, unless it gets the next one in time.
    const stopTokens = this.#session.store.subscribe(({ session }) => {
      if (session && session.token !== this.#usedToken && this.#client.connected) {
        this.#usedToken = session.token;
        this.send("/app/auth", { token: session.token });
      }
    });
    this.#stopListening = () => {
      document.removeEventListener("visibilitychange", onVisibility);
      window.removeEventListener("focus", onFocus);
      stopTokens();
    };
    this.#client.activate();
  }

  stop() {
    clearTimeout(this.#hidden);
    this.#stopListening?.();
    void this.#client.deactivate();
  }

  /** Returns false when there is no connection. */
  send(destination: string, body: object): boolean {
    if (!this.#client.connected) return false;
    this.#client.publish({ destination, body: JSON.stringify(body) });
    return true;
  }

  /** Listens to a topic, also after a reconnect, until the returned function is called. */
  watch(destination: string): () => void {
    let topic = this.#topics.get(destination);
    if (!topic) {
      topic = { watchers: 0 };
      this.#topics.set(destination, topic);
      if (this.#client.connected) this.#subscribe(destination, topic);
    }
    topic.watchers++;
    const watched = topic;
    let done = false;
    return () => {
      if (done) return;
      done = true;
      if (--watched.watchers > 0 || this.#topics.get(destination) !== watched) return;
      this.#topics.delete(destination);
      if (this.#client.connected) watched.subscription?.unsubscribe();
    };
  }

  on<K extends keyof Signals>(signal: K, listener: Listener<K>): () => void {
    this.#listeners[signal].add(listener);
    return () => this.#listeners[signal].delete(listener);
  }

  #emit<K extends keyof Signals>(signal: K, payload: Signals[K]) {
    for (const listener of this.#listeners[signal]) listener(payload);
  }

  async #prepare() {
    if (this.#failures > 0) {
      // After an outage, not everyone should come back in the same second.
      const pause = Math.min(FIRST_RETRY_MS * 2 ** (this.#failures - 1), MAX_RETRY_MS / 2);
      await sleep(Math.random() * pause);
    }
    try {
      const token = this.#tokenRefused
        ? await this.#session.refresh(this.#usedToken)
        : await this.#session.token();
      this.#usedToken = token;
      this.#tokenRefused = false;
      this.#client.connectHeaders = { Authorization: `Bearer ${token}` };
    } catch {
      // No token: the server refuses the connection, and we try again later.
      this.#client.connectHeaders = {};
    }
  }

  #connected() {
    this.#failures = 0;
    this.#client.subscribe("/user/queue/events", ({ body }) => this.#event(body));
    this.#client.subscribe("/user/queue/acks", ({ body }) =>
      this.#emit("ack", JSON.parse(body) as Ack),
    );
    for (const [destination, topic] of this.#topics) this.#subscribe(destination, topic);
    this.status.setState({ online: true });
    if (this.#lostAt !== null) {
      measure({ name: "chat offline", ms: Date.now() - this.#lostAt });
      this.#lostAt = null;
    }
    if (this.#connectedBefore) this.#emit("reconnected", undefined);
    this.#connectedBefore = true;
  }

  #subscribe(destination: string, topic: Topic) {
    topic.subscription = this.#client.subscribe(destination, ({ body }) => this.#event(body));
  }

  #event(body: string) {
    this.#emit("event", JSON.parse(body) as LiveEvent);
  }

  #refused(code: string | undefined) {
    if (code === "TOKEN_EXPIRED" || code === "UNAUTHENTICATED") this.#tokenRefused = true;
    if (code === "NOT_FOUND") {
      this.#topics.clear();
      this.#emit("refused", undefined);
    }
  }

  #closed(event: CloseEvent) {
    this.#failures++;
    if (!this.#client.active) this.#lostAt = null;
    else if (this.status.getState().online) this.#lostAt = Date.now();
    this.status.setState({ online: false });
    // The user has more tabs open than allowed. Coming back at once would close the next one.
    if (event.reason === "TOO_MANY_SESSIONS") void this.#client.deactivate();
  }
}

function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms));
}
