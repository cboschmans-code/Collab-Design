import { PROTOCOL_VERSION } from "@collab/canvas-model";
import { HocuspocusProvider, HocuspocusProviderWebsocket } from "@hocuspocus/provider";
import { IndexeddbPersistence } from "y-indexeddb";
import type { Awareness } from "y-protocols/awareness";
import type * as Y from "yjs";
import { version as YJS_VERSION } from "yjs/package.json";
import { z } from "zod";
import { createStore } from "zustand/vanilla";
import type { AuthSession } from "@/shared/auth";
import { deleteCanvasCopy, uuid7 } from "@/shared/lib";
import { measure } from "@/shared/telemetry";
import type { OnTransportEvent, SessionEnd, SyncTransport, TransportStatus } from "./transport";

/** From the canvas sync doc. After any other code, the provider connects again by itself. */
const ENDS: Partial<Record<number, SessionEnd>> = {
  1009: "too-big",
  4403: "no-access",
  4404: "deleted",
  4409: "mode-changed",
  4426: "old-version",
};
const TOKEN_REFUSED = 4401;
const MAX_REFUSALS = 5;
const COPY_PATIENCE_MS = 2_000;
const FLUSH_PATIENCE_MS = 20_000;

const message = z.discriminatedUnion("type", [
  z.object({
    type: z.literal("server.info"),
    data: z.object({ yjsVersion: z.string(), protocolVersion: z.number() }),
  }),
  z.object({
    type: z.literal("access.changed"),
    data: z.object({ access: z.enum(["EDIT", "VIEW"]) }),
  }),
  z.object({ type: z.literal("limit.editors"), data: z.object({ max: z.number() }) }),
  z.object({ type: z.literal("readonly.redis") }),
  z.object({ type: z.literal("size.warning") }),
  z.object({ type: z.literal("saved"), data: z.object({ flushId: z.string().optional() }) }),
  z.object({ type: z.literal("comment.changed") }),
  z.object({ type: z.literal("document.renamed"), data: z.object({ title: z.string() }) }),
]);

const major = (version: string) => version.split(".")[0];

/** Working together: through canvas sync, with a copy in the browser for when there is no connection. */
export function hocuspocusTransport({
  url,
  documentId,
  doc,
  awareness,
  auth,
  copyName,
  onEvent,
}: {
  url: string;
  documentId: string;
  doc: Y.Doc;
  awareness: Awareness;
  auth: Pick<AuthSession, "token" | "refresh">;
  /** Null for who can only look: they have no edits to keep. */
  copyName: string | null;
  onEvent: OnTransportEvent;
}): SyncTransport {
  const status = createStore<TransportStatus>(() => ({ online: false, saved: true }));
  let copy: IndexeddbPersistence | null = null;
  let closed = false;
  let refusals = 0;
  let isFull = false;
  /** What we wait for, and since when. */
  let waiting: { name: "canvas open" | "canvas offline"; since: number } | null = null;
  /** Canvas sync takes one at a time. */
  let flushing: Promise<void> = Promise.resolve();
  const flushed = new Map<string, () => void>();

  const socket = new HocuspocusProviderWebsocket({ url, autoConnect: false, maxDelay: 15_000 });
  const provider = new HocuspocusProvider({
    websocketProvider: socket,
    name: documentId,
    document: doc,
    awareness,
    token: () => (refusals > 0 ? auth.refresh() : auth.token()),
    onSynced: () => {
      refusals = 0;
      if (waiting) measure({ name: waiting.name, ms: Date.now() - waiting.since });
      waiting = null;
      status.setState({ online: true });
      onEvent({ type: "synced" });
    },
    onUnsyncedChanges: ({ number }) => status.setState({ saved: number === 0 }),
    onAuthenticationFailed: ({ reason }) => {
      isFull = reason === "limit.viewers";
    },
    onClose: ({ event }) => {
      const { online } = status.getState();
      status.setState({ online: false });
      if (closed) return;
      if (online) waiting = { name: "canvas offline", since: Date.now() };
      if (event.code === TOKEN_REFUSED && ++refusals > MAX_REFUSALS) return end("failed");
      const why = ENDS[event.code];
      if (why) end(isFull ? "full" : why);
    },
    onStateless: ({ payload }) => {
      const parsed = message.safeParse(parse(payload));
      if (parsed.success) receive(parsed.data);
    },
  });

  function receive(it: z.infer<typeof message>) {
    switch (it.type) {
      case "server.info":
        if (
          it.data.protocolVersion !== PROTOCOL_VERSION ||
          major(it.data.yjsVersion) !== major(YJS_VERSION)
        ) {
          end("old-version");
        }
        break;
      case "access.changed":
        onEvent({ type: "access", access: it.data.access });
        break;
      case "limit.editors":
        onEvent({ type: "editor-limit", max: it.data.max });
        break;
      case "readonly.redis":
        onEvent({ type: "paused" });
        break;
      case "size.warning":
        onEvent({ type: "large" });
        break;
      case "saved":
        flushed.get(it.data.flushId ?? "")?.();
        break;
      case "comment.changed":
        onEvent({ type: "comments" });
        break;
      case "document.renamed":
        onEvent({ type: "renamed", title: it.data.title });
    }
  }

  function end(why: SessionEnd) {
    if (closed) return;
    // It is not theirs any more, so it must not stay on their computer either.
    if (copyName && (why === "no-access" || why === "deleted")) {
      void close().then(() => deleteCanvasCopy(copyName));
    } else {
      void close();
    }
    onEvent({ type: "ended", why });
  }

  async function flush() {
    const flushId = uuid7();
    const isStored = new Promise<void>((resolve) => flushed.set(flushId, resolve));
    try {
      await inTime(isSaved());
      provider.sendStateless(JSON.stringify({ type: "flush", data: { flushId } }));
      await inTime(isStored);
    } finally {
      flushed.delete(flushId);
    }
  }

  /** Our edits have to be there first, or the version would be without them. */
  function isSaved() {
    return new Promise<void>((resolve) => {
      const done = ({ online, saved }: TransportStatus) => online && saved;
      if (done(status.getState())) return resolve();
      const stop = status.subscribe((state) => {
        if (!done(state)) return;
        stop();
        resolve();
      });
    });
  }

  async function close() {
    if (closed) return;
    closed = true;
    provider.destroy();
    socket.destroy();
    await copy?.destroy();
  }

  return {
    status,
    connect() {
      waiting = { name: "canvas open", since: Date.now() };
      void (async () => {
        if (copyName) {
          copy = new IndexeddbPersistence(copyName, doc);
          // Some browsers never open a database, such as in a private window. Then without.
          await Promise.race([copy.whenSynced, sleep(COPY_PATIENCE_MS)]);
        }
        if (closed) return;
        provider.attach();
        void socket.connect();
      })();
    },
    flush() {
      const next = flushing.then(flush);
      flushing = next.catch(() => undefined);
      return next;
    },
    disconnect: close,
  };
}

/** The connection can break at any moment, and then no answer comes. */
function inTime(work: Promise<void>): Promise<void> {
  const tooLate = sleep(FLUSH_PATIENCE_MS).then(() => {
    throw new Error("The canvas was not stored in time");
  });
  return Promise.race([work, tooLate]);
}

const sleep = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms));

function parse(payload: string): unknown {
  try {
    return JSON.parse(payload);
  } catch {
    return null;
  }
}
