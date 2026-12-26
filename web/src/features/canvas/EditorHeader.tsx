import type { Workspace } from "@collab/api-client";
import {
  ArrowLeft,
  Circle,
  Download,
  Frame,
  Hand,
  History,
  Image,
  type LucideIcon,
  MessageCircle,
  MessagesSquare,
  MousePointer2,
  Redo2,
  Spline,
  Square,
  Type,
  Undo2,
} from "lucide-react";
import { type ReactNode, useState } from "react";
import { Link } from "react-router";
import { useStore } from "zustand";
import { errorText, useApi } from "@/shared/api";
import { Button, IconButton, Menu, MenuItem, toast } from "@/shared/ui";
import { UserAvatar } from "@/shared/users";
import { useCanEdit, useEditor, useEditorState, useSessionState } from "./context";
import type { SidePanel, Tool } from "./editorState";
import { ExportDialog } from "./ExportDialog";
import { TOOL_KEYS } from "./interaction/shortcuts";
import { EditableName } from "./panels/Panel";
import { renameCanvas } from "./queries";
import type { CanvasStage } from "./scene/CanvasStage";
import { ShareDialog } from "./ShareDialog";

const TOOLS: [Tool, string, LucideIcon][] = [
  ["select", "Select", MousePointer2],
  ["hand", "Move around", Hand],
  ["frame", "Frame", Frame],
  ["rect", "Rectangle", Square],
  ["ellipse", "Ellipse", Circle],
  ["text", "Text", Type],
  ["connector", "Connector", Spline],
  ["comment", "Comment", MessageCircle],
];
/** Also for who can only look. */
const FOR_ALL: Tool[] = ["select", "hand", "comment"];
const MAX_AVATARS = 5;
const ZOOMS = [0.5, 1, 2];

export function EditorHeader({
  workspace,
  stage,
  onChooseImage,
}: {
  workspace: Workspace;
  stage: CanvasStage | null;
  onChooseImage: () => void;
}) {
  const { session } = useEditor();
  const canEdit = useCanEdit();
  const canUndo = useSessionState((it) => it.canUndo);
  const canRedo = useSessionState((it) => it.canRedo);
  const [isSharing, setSharing] = useState(false);
  return (
    <header className="flex h-12 shrink-0 items-center gap-2 border-b border-slate-200 px-2">
      <Link
        to={`/w/${workspace.slug}/canvas`}
        aria-label="All canvases"
        title="All canvases"
        className="rounded p-1.5 text-slate-500 hover:bg-slate-200"
      >
        <ArrowLeft size={18} />
      </Link>
      <Title />
      <SaveState />
      <div role="toolbar" aria-label="Tools" className="mx-auto flex items-center gap-0.5">
        {TOOLS.map(([tool, label, Icon]) => (
          <ToolButton
            key={tool}
            tool={tool}
            label={label}
            disabled={!canEdit && !FOR_ALL.includes(tool)}
          >
            <Icon size={18} />
          </ToolButton>
        ))}
        <IconButton label="Picture (Shift+Ctrl+K)" disabled={!canEdit} onClick={onChooseImage}>
          <Image size={18} />
        </IconButton>
        <span className="mx-1 h-5 border-l border-slate-300" />
        <IconButton
          label="Undo (Ctrl+Z)"
          disabled={!canEdit || !canUndo}
          onClick={() => session.undo()}
        >
          <Undo2 size={18} />
        </IconButton>
        <IconButton
          label="Redo (Ctrl+Shift+Z)"
          disabled={!canEdit || !canRedo}
          onClick={() => session.redo()}
        >
          <Redo2 size={18} />
        </IconButton>
      </div>
      <People />
      {stage && <Zoom stage={stage} />}
      <PanelButton panel="comments" label="Comments">
        <MessagesSquare size={18} />
      </PanelButton>
      <PanelButton panel="versions" label="Versions">
        <History size={18} />
      </PanelButton>
      <ExportButton />
      <Button look="primary" onClick={() => setSharing(true)}>
        Share
      </Button>
      {isSharing && (
        <ShareDialog
          documentId={session.documentId}
          workspace={workspace}
          onClose={() => setSharing(false)}
        />
      )}
    </header>
  );
}

function PanelButton({
  panel,
  label,
  children,
}: {
  panel: SidePanel;
  label: string;
  children: ReactNode;
}) {
  const { editor } = useEditor();
  const isOpen = useEditorState((it) => it.panel === panel);
  return (
    <IconButton
      label={label}
      aria-pressed={isOpen}
      onClick={() => editor.setState({ panel: isOpen ? "properties" : panel })}
      className={isOpen ? "bg-accent-soft text-slate-900" : ""}
    >
      {children}
    </IconButton>
  );
}

function ExportButton() {
  const [isOpen, setOpen] = useState(false);
  const [exportId, setExportId] = useState<string | null>(null);
  return (
    <>
      <IconButton label="Export" onClick={() => setOpen(true)}>
        <Download size={18} />
      </IconButton>
      {isOpen && (
        <ExportDialog exportId={exportId} onExport={setExportId} onClose={() => setOpen(false)} />
      )}
    </>
  );
}

function Title() {
  const api = useApi();
  const { session } = useEditor();
  const title = useSessionState((it) => it.title);
  const canEdit = useCanEdit();
  const rename = (to: string) => {
    session.state.setState({ title: to });
    renameCanvas(api, session.documentId, to).catch((error: unknown) => {
      session.state.setState({ title });
      toast(errorText(error));
    });
  };
  return (
    <h1 className="flex max-w-60 min-w-0 font-medium">
      <EditableName name={title} label="Name of the canvas" canEdit={canEdit} onRename={rename} />
    </h1>
  );
}

function SaveState() {
  const { session } = useEditor();
  const { online, saved } = useStore(session.transport.status);
  const canEdit = useCanEdit();
  if (!canEdit && saved) return null;
  return (
    <span role="status" className="text-xs whitespace-nowrap text-slate-500">
      {saved ? "Saved" : online ? "Saving…" : "Not saved yet"}
    </span>
  );
}

function ToolButton({
  tool,
  label,
  disabled,
  children,
}: {
  tool: Tool;
  label: string;
  disabled: boolean;
  children: ReactNode;
}) {
  const { editor } = useEditor();
  const isActive = useEditorState((it) => it.tool === tool);
  return (
    <IconButton
      label={`${label} (${TOOL_KEYS[tool]})`}
      aria-pressed={isActive}
      disabled={disabled}
      onClick={() => editor.setState({ tool })}
      className={isActive ? "bg-accent text-white hover:bg-accent hover:text-white" : ""}
    >
      {children}
    </IconButton>
  );
}

/** Who else is here. A click follows what they are looking at. */
function People() {
  const { session, editor } = useEditor();
  const peers = useStore(session.peers);
  const following = useEditorState((it) => it.following);
  // Someone with two windows is still one person.
  const people = [...new Map(peers.map((it) => [it.user.id, it])).values()];
  return (
    <ul aria-label="Also here" className="flex items-center gap-1">
      {people.slice(0, MAX_AVATARS).map(({ client, user, colour }) => (
        <li key={client}>
          <button
            type="button"
            aria-pressed={following === client}
            aria-label={`Follow ${user.name}`}
            title={`Follow ${user.name}`}
            onClick={() => editor.setState({ following: following === client ? null : client })}
            className={`flex rounded-md ring-2 ${following === client ? "ring-offset-2" : ""}`}
            style={{ "--tw-ring-color": colour } as object}
          >
            <UserAvatar id={user.id} size={26} />
          </button>
        </li>
      ))}
      {people.length > MAX_AVATARS && (
        <li className="text-xs text-slate-600">+{people.length - MAX_AVATARS}</li>
      )}
    </ul>
  );
}

function Zoom({ stage }: { stage: CanvasStage }) {
  const zoom = useStore(stage.camera, (it) => it.zoom);
  return (
    <Menu
      align="end"
      trigger={
        <button
          type="button"
          aria-label="Zoom"
          className="w-14 rounded px-1 py-1.5 text-sm tabular-nums hover:bg-slate-200"
        >
          {Math.round(zoom * 100)}%
        </button>
      }
    >
      <MenuItem onSelect={() => stage.fit()}>Show everything</MenuItem>
      {ZOOMS.map((it) => (
        <MenuItem key={it} onSelect={() => stage.show(stage.viewport.center, it)}>
          {it * 100}%
        </MenuItem>
      ))}
    </Menu>
  );
}
