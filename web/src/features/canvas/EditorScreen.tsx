import type { CanvasDocument, CanvasVersion, Workspace } from "@collab/api-client";
import { useCallback, useEffect, useEffectEvent, useRef, useState } from "react";
import { useSearchParams } from "react-router";
import { useStore } from "zustand";
import { toast } from "@/shared/ui";
import { Commands } from "./commands";
import { useLiveComments, useThreads } from "./commentQueries";
import { EditorContext, useEditor, useEditorState, useSessionState, useView } from "./context";
import { EditorHeader } from "./EditorHeader";
import { createEditorStore, openPage } from "./editorState";
import { placeOf } from "./interaction/commentPlace";
import { CommentPins } from "./overlay/CommentPins";
import { CommentsPanel } from "./panels/CommentsPanel";
import { LayersPanel } from "./panels/LayersPanel";
import { PagesPanel } from "./panels/PagesPanel";
import { PropertiesPanel } from "./panels/PropertiesPanel";
import { VersionsPanel } from "./panels/VersionsPanel";
import type { CanvasStage } from "./scene/CanvasStage";
import { type CanvasSession, readOnlyReason } from "./session/CanvasSession";
import { Stage } from "./Stage";
import { VersionPreview } from "./VersionPreview";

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
  return (
    <EditorContext value={context}>
      <Contents document={document} workspace={workspace} />
    </EditorContext>
  );
}

function Contents({ document, workspace }: { document: CanvasDocument; workspace: Workspace }) {
  const [stage, setStage] = useState<CanvasStage | null>(null);
  const [version, setVersion] = useState<CanvasVersion | null>(null);
  const imageInput = useRef<HTMLInputElement>(null);
  const panel = useEditorState((it) => it.panel);
  useLiveComments(document.collaborationEnabled);
  // Another panel means that one is done with the versions.
  const shown = panel === "versions" ? version : null;
  const close = () => setVersion(null);
  return (
    <>
      <AddressBar stage={stage} />
      {!shown && (
        <>
          <EditorHeader
            workspace={workspace}
            stage={stage}
            onChooseImage={() => imageInput.current?.click()}
          />
          <Banner />
        </>
      )}
      <div className="flex min-h-0 flex-1">
        {shown ? (
          <div className="flex min-w-0 flex-1 flex-col">
            <VersionPreview version={shown} document={document} onClose={close} />
          </div>
        ) : (
          <>
            <aside className="flex w-60 shrink-0 flex-col border-r border-slate-200 max-lg:hidden">
              <PagesPanel />
              <LayersPanel />
            </aside>
            <Stage
              workspaceId={document.workspaceId}
              imageInput={imageInput}
              onStage={setStage}
              overlay={(it) => <CommentPins stage={it} />}
            />
          </>
        )}
        <aside
          className={`flex shrink-0 flex-col border-l border-slate-200 ${panel === "properties" ? "w-60 max-lg:hidden" : "w-80"}`}
        >
          {panel === "properties" && <PropertiesPanel />}
          {panel === "comments" && (
            <CommentsPanel workspaceId={document.workspaceId} stage={stage} />
          )}
          {panel === "versions" && <VersionsPanel shown={shown} onShow={setVersion} />}
        </aside>
      </div>
    </>
  );
}

/** Keeps the page and the address the same, and goes to what a link is about. */
function AddressBar({ stage }: { stage: CanvasStage | null }) {
  const { editor } = useEditor();
  const { view, version } = useView();
  const [params, setParams] = useSearchParams();
  const pageId = useStore(editor, (it) => it.pageId);
  const isReady = useSessionState((it) => it.ready);
  const page = params.get("page");
  const node = params.get("node");
  const comment = params.get("comment");
  /** What the address said when we last did what it says. */
  const done = useRef<{ page: string | null; node: string | null }>({ page: null, node: null });
  /** Pages that we put in the address ourselves. It changes a moment later than the editor does. */
  const written = useRef(new Set<string>());
  /** With our own changes, which `params` gets a moment later: two at once would undo each other. */
  const latest = useRef(params);
  useEffect(() => {
    latest.current = params;
  }, [params]);
  const write = useCallback(
    (change: (params: URLSearchParams) => void) => {
      const next = new URLSearchParams(latest.current);
      change(next);
      latest.current = next;
      setParams(next, { replace: true });
    },
    [setParams],
  );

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
      if (state.thread !== before.thread) {
        write((it) => (state.thread ? it.set("comment", state.thread) : it.delete("comment")));
      }
      if (!state.pageId || state.pageId === before.pageId) return;
      const to = state.pageId;
      written.current.add(to);
      write((it) => {
        it.set("page", to);
        const wanted = it.get("node");
        if (wanted && view.node(wanted)?.pageId !== to) it.delete("node");
      });
    });
  }, [editor, write, view]);

  useEffect(() => {
    // When it is about what is open already, we wrote it ourselves.
    if (comment && comment !== editor.getState().thread) {
      editor.setState({ wantedThread: comment });
    }
  }, [editor, comment]);
  const wanted = useStore(editor, (it) => it.wantedThread);
  return wanted ? (
    <LinkToComment
      key={wanted}
      id={wanted}
      stage={stage}
      onGone={() => write((it) => it.delete("comment"))}
    />
  ) : null;
}

/** Opens the comments that a link is about, also when they were resolved since. */
function LinkToComment({
  id,
  stage,
  onGone,
}: {
  id: string;
  stage: CanvasStage | null;
  onGone: () => void;
}) {
  const { session, editor } = useEditor();
  const isReady = useSessionState((it) => it.ready);
  const open = useThreads(false);
  const inOpen = open.data?.find((it) => it.id === id);
  const resolved = useThreads(true, open.isSuccess && !inOpen);
  const thread = inOpen ?? resolved.data?.find((it) => it.id === id);
  const isGone = !thread && open.isSuccess && resolved.isSuccess && !resolved.isFetching;
  const forget = useEffectEvent(onGone);
  useEffect(() => {
    if (isGone) {
      toast("This comment does not exist any more.");
      editor.setState({ wantedThread: null });
      forget();
    } else if (thread && isReady && stage) {
      const { id: threadId, pageId } = thread;
      editor.setState({ panel: "comments", thread: threadId, wantedThread: null, draft: null });
      const place = placeOf(thread, session.view.node);
      const has = session.view.pages.some((it) => it.id === pageId);
      if (place && has) stage.goTo(pageId, place);
    }
  }, [isGone, thread, isReady, stage, editor, session]);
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
