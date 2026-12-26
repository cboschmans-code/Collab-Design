import type { CanvasDocument, Workspace } from "@collab/api-client";
import { useEffect, useRef, useState } from "react";
import { useSearchParams } from "react-router";
import { useStore } from "zustand";
import { Commands } from "./commands";
import { EditorContext, useEditor, useSessionState, useView } from "./context";
import { EditorHeader } from "./EditorHeader";
import { createEditorStore, openPage } from "./editorState";
import { LayersPanel } from "./panels/LayersPanel";
import { PagesPanel } from "./panels/PagesPanel";
import { PropertiesPanel } from "./panels/PropertiesPanel";
import type { CanvasStage } from "./scene/CanvasStage";
import { type CanvasSession, readOnlyReason } from "./session/CanvasSession";
import { Stage } from "./Stage";

export function EditorScreen({
  session,
  document,
  workspace,
}: {
  session: CanvasSession;
  document: CanvasDocument;
  workspace: Workspace;
}) {
  const [context] = useState(() => {
    const editor = createEditorStore();
    return { session, editor, commands: new Commands(session, editor) };
  });
  const [stage, setStage] = useState<CanvasStage | null>(null);
  const imageInput = useRef<HTMLInputElement>(null);
  return (
    <EditorContext value={context}>
      <AddressBar stage={stage} />
      <EditorHeader
        back={`/w/${workspace.slug}/canvas`}
        stage={stage}
        onChooseImage={() => imageInput.current?.click()}
      />
      <Banner />
      <div className="flex min-h-0 flex-1">
        <aside className="flex w-60 shrink-0 flex-col border-r border-slate-200 max-lg:hidden">
          <PagesPanel />
          <LayersPanel />
        </aside>
        <Stage workspaceId={document.workspaceId} imageInput={imageInput} onStage={setStage} />
        <aside className="flex w-60 shrink-0 flex-col border-l border-slate-200 max-lg:hidden">
          <PropertiesPanel />
        </aside>
      </div>
    </EditorContext>
  );
}

/** Keeps the page and the address the same, and goes to the node that a link is about. */
function AddressBar({ stage }: { stage: CanvasStage | null }) {
  const { editor } = useEditor();
  const { view, version } = useView();
  const [params, setParams] = useSearchParams();
  const pageId = useStore(editor, (it) => it.pageId);
  const isReady = useSessionState((it) => it.ready);
  const page = params.get("page");
  const node = params.get("node");
  /** What the address said when we last did what it says. */
  const done = useRef<{ page: string | null; node: string | null }>({ page: null, node: null });
  /** Pages that we put in the address ourselves. It changes a moment later than the editor does. */
  const written = useRef(new Set<string>());

  useEffect(() => {
    const has = (id: string | null) => view.pages.some((it) => it.id === id);
    if (node && node !== done.current.node) {
      const found = view.node(node);
      if (found) {
        done.current = { page, node };
        openPage(editor, found.pageId);
        editor.setState({ selection: [node] });
        stage?.fit([node]); // without a stage yet, it starts at the selection
        return;
      }
      if (!isReady) return; // it may still arrive
    }
    if (page && page !== done.current.page && has(page)) {
      done.current.page = page;
      if (!written.current.delete(page)) openPage(editor, page);
    } else if (!has(pageId) && (isReady || !page)) {
      // The first one, also when someone deletes the page that we are on.
      const [first] = view.pages;
      if (first) openPage(editor, first.id);
    }
  }, [editor, stage, view, version, page, node, pageId, isReady]);

  useEffect(() => {
    // Only when the person goes to another page: until then, the address is what they asked for.
    return editor.subscribe((state, before) => {
      if (!state.pageId || state.pageId === before.pageId) return;
      const to = state.pageId;
      written.current.add(to);
      setParams(
        (old) => {
          const next = new URLSearchParams(old);
          next.set("page", to);
          const wanted = next.get("node");
          if (wanted && view.node(wanted)?.pageId !== to) next.delete("node");
          return next;
        },
        { replace: true },
      );
    });
  }, [editor, setParams, view]);
  return null;
}

function Banner() {
  const { session } = useEditor();
  const state = useSessionState((it) => it);
  const { online } = useStore(session.transport.status);
  const text = bannerText();
  return (
    text && (
      <p role="status" className="bg-amber-100 px-4 py-1.5 text-center text-sm">
        {text}
      </p>
    )
  );

  function bannerText(): string | null {
    switch (readOnlyReason(state)) {
      case "loading":
        return session.view.pages.length > 0
          ? "This is the copy on this computer. You can edit once the newest version is here."
          : null;
      case "access":
        return "You can look at this canvas, but not change it.";
      case "editor-limit":
        return `${state.editorLimit} people are editing already. You can look, and edit when someone leaves.`;
      case "paused":
        return "Changes cannot be saved right now. You can edit again in a moment.";
      case null:
        if (!online) return "No connection. Your changes are sent as soon as it is back.";
        return state.isLarge
          ? "This canvas is getting too large. Move a part of it to another canvas."
          : null;
    }
  }
}
