import { PROTOCOL_VERSION } from "@collab/canvas-model";
import { HocuspocusProvider, HocuspocusProviderWebsocket } from "@hocuspocus/provider";
import { IndexeddbPersistence } from "y-indexeddb";
import type { Awareness } from "y-protocols/awareness";
import type * as Y from "yjs";
import { version as YJS_VERSION } from "yjs/package.json";
import { z } from "zod";
import { createStore } from "zustand/vanilla";
import type { AuthSession } from "@/shared/auth";
import { deleteCanvasCopy } from "@/shared/lib";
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

  const socket = new HocuspocusProviderWebsocket({ url, autoConnect: false, maxDelay: 15_000 });
  const provider = new HocuspocusProvider({
    websocketProvider: socket,
    name: documentId,
    document: doc,
    awareness,
    token: () => (refusals > 0 ? auth.refresh() : auth.token()),
    onSynced: () => {
      refusals = 0;
      status.setState({ online: true });
      onEvent({ type: "synced" });
    },
    onUnsyncedChanges: ({ number }) => status.setState({ saved: number === 0 }),
    onAuthenticationFailed: ({ reason }) => {
      isFull = reason === "limit.viewers";
    },
    onClose: ({ event }) => {
      status.setState({ online: false });
      if (closed) return;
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
    disconnect: close,
  };
}

const sleep = (ms: number) => new Promise<void>((resolve) => setTimeout(resolve, ms));

function parse(payload: string): unknown {
  try {
    return JSON.parse(payload);
  } catch {
    return null;
  }
}
