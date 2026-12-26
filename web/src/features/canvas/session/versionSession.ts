import type { CanvasDocument } from "@collab/api-client";
import * as Y from "yjs";
import { createStore } from "zustand/vanilla";
import { CanvasSession } from "./CanvasSession";
import type { TransportStatus } from "./transport";

/** A version from before, to look at. It has a document of its own, and no line to the server. */
export function openVersion(
  { id, title }: Pick<CanvasDocument, "id" | "title">,
  user: { id: string; name: string },
  state: Uint8Array,
): CanvasSession {
  const session = new CanvasSession({ id, title, myAccess: "VIEW" }, user, ({ doc, onEvent }) => ({
    status: createStore<TransportStatus>(() => ({ online: true, saved: true })),
    connect() {
      if (state.length > 0) Y.applyUpdate(doc, state);
      onEvent({ type: "synced" });
    },
    flush: () => Promise.reject(new Error("A version does not change")),
    disconnect: () => Promise.resolve(),
  }));
  session.open();
  return session;
}
