import type { ApiClients, CanvasDocument } from "@collab/api-client";
import { canvasRoots, ensurePage, LOCAL_ORIGIN } from "@collab/canvas-model";
import { Awareness } from "y-protocols/awareness";
import * as Y from "yjs";
import { createStore, type StoreApi } from "zustand/vanilla";
import type { AuthSession } from "@/shared/auth";
import { canvasCopyName, deleteCanvasCopy } from "@/shared/lib";
import { DocumentView } from "./DocumentView";
import { hocuspocusTransport } from "./hocuspocusTransport";
import { type Peer, peersOf, PresenceSender } from "./presence";
import { restTransport } from "./restTransport";
import type { SessionEnd, SyncTransport, TransportEvent } from "./transport";

/** Why the canvas can only be looked at. */
export type ReadOnlyReason = "loading" | "access" | "editor-limit" | "paused";

export interface SessionState {
  /** The canvas has been complete at least once, so there is something to work on. */
  ready: boolean;
  ended: SessionEnd | null;
  title: string;
  access: "EDIT" | "VIEW";
  editorLimit: number | null;
  paused: boolean;
  isLarge: boolean;
  /** Goes up when the comments may be different from what we have. */
  commentsVersion: number;
  canUndo: boolean;
  canRedo: boolean;
}

export type CreateTransport = (parts: {
  doc: Y.Doc;
  awareness: Awareness;
  onEvent: (event: TransportEvent) => void;
}) => SyncTransport;

/** One open canvas: the document, who else is there, and the line to the server. */
export class CanvasSession {
  readonly documentId: string;
  readonly doc = new Y.Doc();
  readonly awareness = new Awareness(this.doc);
  readonly view = new DocumentView(this.doc);
  /** Everyone else who has this canvas open. */
  readonly peers = createStore<readonly Peer[]>(() => []);
  readonly presence: PresenceSender;
  readonly state: StoreApi<SessionState>;
  readonly transport: SyncTransport;
  readonly #undo: Y.UndoManager;

  constructor(
    { id, title, myAccess }: Pick<CanvasDocument, "id" | "title" | "myAccess">,
    user: { id: string; name: string },
    createTransport: CreateTransport,
  ) {
    this.documentId = id;
    this.presence = new PresenceSender(this.awareness, user);
    this.awareness.on("change", () => this.peers.setState(peersOf(this.awareness), true));
    this.state = createStore<SessionState>(() => ({
      ready: false,
      ended: null,
      title,
      access: myAccess,
      editorLimit: null,
      paused: false,
      isLarge: false,
      commentsVersion: 0,
      canUndo: false,
      canRedo: false,
    }));
    const { nodes, pages, pageOrder } = canvasRoots(this.doc);
    // Only what this person did here: undo never takes back the work of others.
    this.#undo = new Y.UndoManager([nodes, pages, pageOrder], {
      trackedOrigins: new Set([LOCAL_ORIGIN]),
    });
    const undoChanged = () =>
      this.state.setState({ canUndo: this.#undo.canUndo(), canRedo: this.#undo.canRedo() });
    this.#undo.on("stack-item-added", undoChanged);
    this.#undo.on("stack-item-popped", undoChanged);
    this.transport = createTransport({
      doc: this.doc,
      awareness: this.awareness,
      onEvent: (event) => this.#on(event),
    });
    this.transport.status.subscribe(({ online }, before) => {
      // The limits are told again after each reconnect.
      if (before.online && !online) this.state.setState({ editorLimit: null });
    });
  }

  open() {
    this.transport.connect();
  }

  async close(): Promise<void> {
    this.presence.stop();
    await this.transport.disconnect();
    this.view.destroy();
    this.awareness.destroy();
    this.doc.destroy();
  }

  readonly readOnly = (): ReadOnlyReason | null => readOnlyReason(this.state.getState());

  /**
   * The only way to change the document. All that happens in it is one step to undo. Does nothing for
   * who may not edit, and says so by returning null.
   */
  edit<T>(change: (doc: Y.Doc) => T): T | null {
    if (this.readOnly()) return null;
    this.#undo.stopCapturing();
    const result = this.doc.transact(() => change(this.doc), LOCAL_ORIGIN);
    this.#undo.stopCapturing();
    return result;
  }

  /** Like `edit`, but what is typed without a pause is undone together. */
  type(change: (doc: Y.Doc) => void) {
    if (!this.readOnly()) this.doc.transact(() => change(this.doc), LOCAL_ORIGIN);
  }

  undo() {
    if (!this.readOnly()) this.#undo.undo();
  }

  redo() {
    if (!this.readOnly()) this.#undo.redo();
  }

  #prepare() {
    if (!this.readOnly()) ensurePage(this.doc);
  }

  #commentsChanged() {
    this.state.setState((it) => ({ commentsVersion: it.commentsVersion + 1 }));
  }

  #on(event: TransportEvent) {
    switch (event.type) {
      case "synced":
        this.state.setState({ ready: true, paused: false });
        this.#prepare();
        this.#commentsChanged(); // nothing told us while we were away
        break;
      case "comments":
        this.#commentsChanged();
        break;
      case "ended":
        this.state.setState({ ended: event.why });
        break;
      case "access":
        if (event.access === "VIEW" && !this.transport.status.getState().saved) {
          // The server refuses the edits that are still on their way. Start again without them.
          this.state.setState({ access: "VIEW", ended: "mode-changed" });
          void this.transport.disconnect();
          break;
        }
        this.state.setState({
          access: event.access,
          ...(event.access === "EDIT" && { editorLimit: null }),
        });
        this.#prepare();
        break;
      case "editor-limit":
        this.state.setState({ editorLimit: event.max });
        break;
      case "paused":
        this.state.setState({ paused: true });
        break;
      case "large":
        this.state.setState({ isLarge: true });
        break;
      case "renamed":
        this.state.setState({ title: event.title });
    }
  }
}

export function readOnlyReason(state: SessionState): ReadOnlyReason | null {
  if (state.access === "VIEW") return "access";
  if (state.editorLimit !== null) return "editor-limit";
  if (state.paused) return "paused";
  return state.ready ? null : "loading";
}

/** Opens a canvas the way the workspace wants it: together, or one at a time. */
export function openSession(
  document: CanvasDocument,
  { api, auth, user }: { api: ApiClients; auth: AuthSession; user: { id: string; name: string } },
): CanvasSession {
  const { id, syncUrl, collaborationEnabled, myAccess } = document;
  const copyName = canvasCopyName(user.id, id);
  if (myAccess === "VIEW") {
    // Edits from before would show up here, while the server refuses them.
    void deleteCanvasCopy(copyName);
  }
  const session = new CanvasSession(document, user, ({ doc, awareness, onEvent }) =>
    collaborationEnabled && syncUrl
      ? hocuspocusTransport({
          url: syncUrl,
          documentId: id,
          doc,
          awareness,
          auth,
          copyName: myAccess === "EDIT" ? copyName : null,
          onEvent,
        })
      : restTransport({ api, documentId: id, doc, onEvent }),
  );
  session.open();
  return session;
}
