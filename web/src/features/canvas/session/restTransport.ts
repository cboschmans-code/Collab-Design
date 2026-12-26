import type { ApiClients } from "@collab/api-client";
import { buildProjection } from "@collab/canvas-model";
import * as Y from "yjs";
import { version as YJS_VERSION } from "yjs/package.json";
import { createStore } from "zustand/vanilla";
import { ApiError, unwrap } from "@/shared/api";
import { stateBytes } from "./stateBytes";
import type { OnTransportEvent, SessionEnd, SyncTransport, TransportStatus } from "./transport";

const SAVE_AFTER_MS = 5_000;
/** Someone who never pauses still gets saved. */
const SAVE_WITHIN_MS = 30_000;
const RETRY_MS = 5_000;
const MAX_RETRY_MS = 60_000;
/** Loading is not an edit. */
const REMOTE = "server";

/** One person at a time: loads the whole canvas, and saves it a few seconds after each change. */
export function restTransport({
  api,
  documentId,
  doc,
  onEvent,
}: {
  api: ApiClients;
  documentId: string;
  doc: Y.Doc;
  onEvent: OnTransportEvent;
}): SyncTransport {
  const status = createStore<TransportStatus>(() => ({ online: true, saved: true }));
  const path = { params: { path: { id: documentId } } };
  let baseVersion = 0;
  let changes = 0;
  let savedChanges = 0;
  let unsavedSince = 0;
  let failures = 0;
  let closed = false;
  let timer: ReturnType<typeof setTimeout> | undefined;
  let saving: Promise<void> | null = null;

  async function load() {
    const call = api.canvas.GET("/api/v1/documents/{id}/state", {
      ...path,
      parseAs: "arrayBuffer",
    });
    const [bytes, { response }] = await Promise.all([stateBytes(call), call]);
    if (bytes.length > 0) Y.applyUpdate(doc, bytes, REMOTE);
    baseVersion = Number(response.headers.get("X-Snapshot-Version") ?? 0);
  }

  async function put() {
    const form = new FormData();
    form.set("state", new Blob([Uint8Array.from(Y.encodeStateAsUpdate(doc))]), "state");
    const { projection } = buildProjection(doc, documentId);
    form.set(
      "projection",
      new Blob([JSON.stringify(projection)], { type: "application/json" }),
      "projection",
    );
    form.set("baseVersion", String(baseVersion));
    form.set("yjsVersion", YJS_VERSION);
    const { snapshotVersion, overSoftLimit } = await unwrap(
      api.canvas.PUT("/api/v1/documents/{id}/state", {
        ...path,
        // The client only types the fields; the form is what is sent.
        body: form as never,
        bodySerializer: (body) => body as unknown as FormData,
      }),
    );
    baseVersion = snapshotVersion;
    if (overSoftLimit) onEvent({ type: "large" });
  }

  async function saveOnce() {
    const upTo = changes;
    try {
      await put();
    } catch (error) {
      if (!(error instanceof ApiError) || error.status !== 409) throw error;
      // Someone else saved in the meantime. Yjs merges the two, and nothing is lost.
      await load();
      await put();
    }
    savedChanges = upTo;
    unsavedSince = Date.now();
    failures = 0;
    status.setState({ online: true, saved: savedChanges === changes });
  }

  function save(): Promise<void> {
    clearTimeout(timer);
    if (savedChanges === changes) return Promise.resolve();
    saving ??= saveOnce()
      .catch(failed)
      .finally(() => {
        saving = null;
        if (savedChanges !== changes && !closed) schedule();
      });
    return saving;
  }

  function failed(error: unknown) {
    const why = endOf(error);
    if (why) return end(why);
    failures++;
    status.setState({ online: false });
  }

  function schedule() {
    clearTimeout(timer);
    const left = Math.max(unsavedSince + SAVE_WITHIN_MS - Date.now(), 0);
    const wait =
      failures > 0
        ? Math.min(RETRY_MS * 2 ** failures, MAX_RETRY_MS)
        : Math.min(SAVE_AFTER_MS, left);
    timer = setTimeout(() => void save(), wait);
  }

  const onUpdate = (_: Uint8Array, origin: unknown) => {
    if (origin === REMOTE) return;
    if (changes === savedChanges) unsavedSince = Date.now();
    changes++;
    status.setState({ saved: false });
    schedule();
  };
  const onHide = () => {
    if (document.visibilityState === "hidden") void save();
  };

  function stop() {
    closed = true;
    clearTimeout(timer);
    doc.off("update", onUpdate);
    document.removeEventListener("visibilitychange", onHide);
  }

  function end(why: SessionEnd) {
    if (closed) return;
    stop();
    onEvent({ type: "ended", why });
  }

  return {
    status,
    connect() {
      load().then(
        () => {
          if (closed) return;
          doc.on("update", onUpdate);
          document.addEventListener("visibilitychange", onHide);
          onEvent({ type: "synced" });
        },
        (error: unknown) => end(endOf(error) ?? "failed"),
      );
    },
    async flush() {
      const upTo = changes;
      // One that is under way may have started before the last change.
      await saving;
      await save();
      if (closed || savedChanges < upTo) throw new Error("The canvas was not saved");
    },
    async disconnect() {
      if (closed) return;
      stop();
      // One that is under way may have started before the last change.
      await saving;
      await save();
    },
  };
}

/** Whether there is no point in trying again. */
function endOf(error: unknown): SessionEnd | null {
  if (!(error instanceof ApiError)) return null;
  switch (error.status) {
    case 403:
    case 404:
      return "no-access";
    case 413:
      return "too-big";
    case 423:
      return "mode-changed";
    case 400:
      return "failed";
    default:
      return null;
  }
}
