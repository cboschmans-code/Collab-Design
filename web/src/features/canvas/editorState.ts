import type { Box, NodeChanges, Point } from "@collab/canvas-model";
import { createStore, type StoreApi } from "zustand/vanilla";

export type Tool =
  "select" | "hand" | "rect" | "ellipse" | "text" | "frame" | "connector" | "comment";

/** What the right side of the screen shows. */
export type SidePanel = "properties" | "comments" | "versions";

/** Where a comment is: at a point of the page, or of a node, which it then follows. */
export interface CommentPlace {
  pageId: string;
  anchor: { nodeId?: string | null; x: number; y: number };
}

export interface Guide {
  axis: "x" | "y";
  at: number;
  from: number;
  to: number;
}

/** What this person is doing. Nothing of it is in the document. */
export interface EditorState {
  pageId: string | null;
  tool: Tool;
  /** The space bar is down: any tool moves the page for as long as that lasts. */
  spaceDown: boolean;
  selection: readonly string[];
  /** The text that is being typed in. */
  editing: string | null;
  /** How nodes look during a drag, before that becomes an edit. */
  preview: ReadonlyMap<string, NodeChanges>;
  /** The shape or the selection that is being drawn. */
  outline: { kind: "marquee" | "rect" | "ellipse" | "frame"; box: Box } | null;
  /** The connector that is being drawn. */
  line: readonly Point[] | null;
  /** The node that a connector would hang on. */
  target: string | null;
  guides: readonly Guide[];
  /** Whose view we follow, by awareness client. */
  following: number | null;
  panel: SidePanel;
  /** The comments that are open. */
  thread: string | null;
  /** Comments that a link asks for, until they are found. */
  wantedThread: string | null;
  /** Where the comment goes that is being written. */
  draft: CommentPlace | null;
}

export type EditorStore = StoreApi<EditorState>;

const NOTHING_GOING_ON = {
  preview: new Map(),
  outline: null,
  line: null,
  target: null,
  guides: [],
} satisfies Partial<EditorState>;

export function createEditorStore(): EditorStore {
  return createStore<EditorState>(() => ({
    pageId: null,
    tool: "select",
    spaceDown: false,
    selection: [],
    editing: null,
    following: null,
    panel: "properties",
    thread: null,
    wantedThread: null,
    draft: null,
    ...NOTHING_GOING_ON,
  }));
}

export const clearDrawing = (editor: EditorStore) => editor.setState(NOTHING_GOING_ON);

export function openPage(editor: EditorStore, pageId: string) {
  if (editor.getState().pageId === pageId) return;
  editor.setState({ pageId, selection: [], editing: null, draft: null, ...NOTHING_GOING_ON });
}

export const isPanning = ({ tool, spaceDown }: EditorState) => tool === "hand" || spaceDown;
