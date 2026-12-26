import type { PlainNode } from "@collab/canvas-model";
import { createContext, use, useSyncExternalStore } from "react";
import { useStore } from "zustand";
import type { Commands } from "./commands";
import type { EditorState, EditorStore } from "./editorState";
import { type CanvasSession, readOnlyReason, type SessionState } from "./session/CanvasSession";
import type { DocumentView } from "./session/DocumentView";

export interface Editor {
  session: CanvasSession;
  editor: EditorStore;
  commands: Commands;
}

export const EditorContext = createContext<Editor | null>(null);

export function useEditor(): Editor {
  const editor = use(EditorContext);
  if (!editor) throw new Error("useEditor needs an EditorContext above it");
  return editor;
}

export const useEditorState = <T>(select: (state: EditorState) => T): T =>
  useStore(useEditor().editor, select);

export const useSessionState = <T>(select: (state: SessionState) => T): T =>
  useStore(useEditor().session.state, select);

export const useCanEdit = () => useSessionState((it) => readOnlyReason(it) === null);

/** The document, and a new render whenever it changes. */
export function useView(): { view: DocumentView; version: number } {
  const { view } = useEditor().session;
  return { view, version: useSyncExternalStore(view.subscribe, view.version) };
}

/** The selected nodes that still exist. */
export function useSelected(): PlainNode[] {
  const { view } = useView();
  return useEditorState((it) => it.selection)
    .map(view.node)
    .filter((it) => it !== undefined);
}
