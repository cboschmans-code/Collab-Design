import type { CanvasDocument, CanvasVersion } from "@collab/api-client";
import { useEffect, useRef, useState } from "react";
import { errorText } from "@/shared/api";
import { useMe } from "@/shared/auth";
import { Button, toast } from "@/shared/ui";
import { Commands } from "./commands";
import { type Editor, EditorContext, useCanEdit, useEditor } from "./context";
import { createEditorStore, openPage } from "./editorState";
import { LayersPanel } from "./panels/LayersPanel";
import { PagesPanel } from "./panels/PagesPanel";
import { useVersionTime } from "./panels/VersionsPanel";
import type { CanvasSession } from "./session/CanvasSession";
import { openVersion } from "./session/versionSession";
import { Stage } from "./Stage";
import { useRestore, useVersionState } from "./versionQueries";

/** An older version in the place of the canvas, to look at and to bring back. */
export function VersionPreview({
  version,
  document,
  onClose,
}: {
  version: CanvasVersion;
  document: CanvasDocument;
  onClose: () => void;
}) {
  const canEdit = useCanEdit();
  const time = useVersionTime()(version);
  const { data: state, isError } = useVersionState(version.version);
  const restore = useRestore();
  return (
    <>
      <div className="flex h-12 shrink-0 items-center gap-3 border-b border-slate-200 bg-amber-50 px-4">
        <p role="status" className="min-w-0 flex-1 truncate">
          This is an older version: <b>{version.name ?? time}</b>
        </p>
        {canEdit && (
          <Button
            look="primary"
            disabled={!state || restore.isPending}
            onClick={() =>
              state &&
              restore.mutate(state, {
                onSuccess: () => {
                  onClose();
                  toast("This version is back, for everyone. Undo takes that back.");
                },
                onError: (error) => toast(errorText(error)),
              })
            }
          >
            Restore this version
          </Button>
        )}
        <Button onClick={onClose}>Back to the canvas</Button>
      </div>
      {isError && (
        <p role="alert" className="p-6 text-red-700">
          This version did not load. It may not be kept any more.
        </p>
      )}
      {state && <Contents key={version.version} state={state} document={document} />}
    </>
  );
}

function Contents({ state, document }: { state: Uint8Array; document: CanvasDocument }) {
  const { id, displayName } = useMe();
  const pageId = useEditor().editor.getState().pageId;
  const imageInput = useRef<HTMLInputElement>(null);
  const [context, setContext] = useState<Editor | null>(null);
  const [from] = useState({ pageId, user: { id, name: displayName } });

  useEffect(() => {
    let session: CanvasSession | null = null;
    const open = () => {
      session = openVersion(document, from.user, state);
      const editor = createEditorStore();
      const { pages } = session.view;
      // The page that one was looking at, if it was there already.
      const page = pages.find((it) => it.id === from.pageId) ?? pages[0];
      if (page) openPage(editor, page.id);
      setContext({ session, editor, commands: new Commands(session, editor) });
    };
    // A large one takes a moment, so let the bar above it show first.
    const timer = setTimeout(open);
    return () => {
      clearTimeout(timer);
      void session?.close();
    };
  }, [document, from, state]);

  if (!context) return null;
  return (
    <EditorContext value={context}>
      <div className="flex min-h-0 flex-1">
        <aside className="flex w-60 shrink-0 flex-col border-r border-slate-200 max-lg:hidden">
          <PagesPanel />
          <LayersPanel />
        </aside>
        <Stage
          workspaceId={document.workspaceId}
          imageInput={imageInput}
          onStage={() => undefined}
        />
      </div>
    </EditorContext>
  );
}
