import type { CanvasDocument, Workspace } from "@collab/api-client";
import { type ReactNode, useEffect, useState } from "react";
import { Link, useParams } from "react-router";
import { useStore } from "zustand";
import { useCurrentWorkspace } from "@/features/workspaces";
import { ApiError, useApi } from "@/shared/api";
import { useMe, useSession } from "@/shared/auth";
import { reloadNewestVersion } from "@/shared/lib";
import { Button, Notice, toast } from "@/shared/ui";
import { EditorScreen } from "./EditorScreen";
import { loadCanvas } from "./queries";
import { type CanvasSession, openSession } from "./session/CanvasSession";
import type { SessionEnd } from "./session/transport";

const REOPEN_MS = 1_000;
const RELOADED = "collab.reloadedForCanvas";
const RELOAD_AGAIN_MS = 5 * 60_000;

/** Opens a canvas, and opens it again when that has to happen in another way. */
export function CanvasEditor() {
  const { documentId = "" } = useParams();
  const workspace = useCurrentWorkspace();
  const [attempt, setAttempt] = useState(0);
  if (!workspace) return null;
  return (
    <Opened
      key={`${documentId} ${attempt}`}
      // Canvas sync knows a canvas by its id in lowercase only.
      documentId={documentId.toLowerCase()}
      workspace={workspace}
      onReopen={() => setAttempt((it) => it + 1)}
    />
  );
}

interface Open {
  session: CanvasSession;
  document: CanvasDocument;
}

function Opened({
  documentId,
  workspace,
  onReopen,
}: {
  documentId: string;
  workspace: Workspace;
  onReopen: () => void;
}) {
  const api = useApi();
  const auth = useSession();
  const { id, displayName } = useMe();
  const [open, setOpen] = useState<Open | null>(null);
  const [error, setError] = useState<unknown>(null);

  // The name can change while the canvas is open. That must not close it.
  const [user] = useState({ id, name: displayName });
  useEffect(() => {
    let gone = false;
    let session: CanvasSession | null = null;
    let hasCopy = true;
    loadCanvas(api, documentId).then(
      (document) => {
        if (gone) return;
        session = openSession(document, { api, auth, user });
        hasCopy = document.syncUrl !== null;
        setOpen({ session, document });
      },
      (reason: unknown) => {
        if (!gone) setError(reason);
      },
    );
    return () => {
      gone = true;
      void session?.close().then(() => {
        // Working together keeps a copy here; one at a time does not.
        if (hasCopy || session?.transport.status.getState().saved) return;
        toast("Your last changes to the canvas were not saved.");
      });
    };
  }, [api, auth, user, documentId]);

  if (error) {
    const isGone = error instanceof ApiError && error.status === 404;
    return isGone ? (
      <Ended why="no-access" workspace={workspace} onReopen={onReopen} />
    ) : (
      <Ended why="failed" workspace={workspace} onReopen={onReopen} />
    );
  }
  if (!open) return <Skeleton />;
  return (
    <Watched key={open.session.documentId} {...open} workspace={workspace} onReopen={onReopen} />
  );
}

/** Shows the editor for as long as the session lasts. */
function Watched({
  session,
  document,
  workspace,
  onReopen,
}: Open & { workspace: Workspace; onReopen: () => void }) {
  const ended = useStore(session.state, (it) => it.ended);
  useEffect(() => {
    const warn = (event: BeforeUnloadEvent) => {
      if (!document.syncUrl && !session.transport.status.getState().saved) event.preventDefault();
    };
    window.addEventListener("beforeunload", warn);
    return () => window.removeEventListener("beforeunload", warn);
  }, [session, document]);
  if (ended) return <Ended why={ended} workspace={workspace} onReopen={onReopen} />;
  return <EditorScreen session={session} document={document} workspace={workspace} />;
}

const ENDS: Record<Exclude<SessionEnd, "mode-changed" | "old-version">, [string, string]> = {
  "no-access": [
    "You cannot open this canvas",
    "It does not exist, or you no longer have access. Its owner can share it with you.",
  ],
  deleted: ["This canvas was deleted", "Nobody can open it any more."],
  full: ["Too many people are looking at this canvas", "Try again when someone has left."],
  "too-big": [
    "This canvas is too large",
    "The last changes could not be saved. Reload the page to go on with what was saved.",
  ],
  failed: ["The canvas did not open", "Check your connection and try again."],
};

function Ended({
  why,
  workspace,
  onReopen,
}: {
  why: SessionEnd;
  workspace: Workspace;
  onReopen: () => void;
}) {
  useEffect(() => {
    if (why === "mode-changed") {
      const timer = setTimeout(onReopen, REOPEN_MS);
      return () => clearTimeout(timer);
    }
    if (why === "old-version" && !hasJustReloaded()) void reloadNewestVersion();
  }, [why, onReopen]);

  if (why === "mode-changed") return <Skeleton />;
  if (why === "old-version") {
    return (
      <Notice title="A new version of Collab is needed">
        <p className="text-slate-600">
          This page reloads by itself. If it does not, wait a few minutes and reload it.
        </p>
      </Notice>
    );
  }
  const [title, text] = ENDS[why];
  return (
    <Notice title={title}>
      <p className="text-slate-600">{text}</p>
      <Actions>
        {(why === "failed" || why === "full") && <Button onClick={onReopen}>Try again</Button>}
        <Link to={`/w/${workspace.slug}/canvas`} className="text-accent underline">
          All canvases
        </Link>
      </Actions>
    </Notice>
  );
}

const Actions = ({ children }: { children: ReactNode }) => (
  <div className="flex items-center gap-4">{children}</div>
);

/** A server that is behind the app would otherwise make it reload for ever. */
function hasJustReloaded(): boolean {
  const last = Number(sessionStorage.getItem(RELOADED) ?? 0);
  if (Date.now() - last < RELOAD_AGAIN_MS) return true;
  sessionStorage.setItem(RELOADED, String(Date.now()));
  return false;
}

function Skeleton() {
  return (
    <div role="status" aria-label="The canvas is loading" className="flex flex-1 flex-col">
      <div className="h-12 border-b border-slate-200" />
      <div className="flex-1 animate-pulse bg-slate-100" />
    </div>
  );
}
