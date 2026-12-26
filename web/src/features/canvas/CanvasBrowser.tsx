import type { CanvasSummary, Workspace } from "@collab/api-client";
import { Ellipsis, Plus, Shapes } from "lucide-react";
import { type FormEvent, useDeferredValue, useState } from "react";
import { Link, useNavigate } from "react-router";
import { useCurrentWorkspace } from "@/features/workspaces";
import { errorText } from "@/shared/api";
import { useMe } from "@/shared/auth";
import { whenOf } from "@/shared/lib";
import { Button, Field, IconButton, Menu, MenuItem, Modal, toast } from "@/shared/ui";
import { useUserName } from "@/shared/users";
import { useCanvasChanges, useCanvases, useCanvasThumbnail } from "./queries";

type Asking = { about: "create" } | { about: "rename" | "delete"; canvas: CanvasSummary };

/** All canvases of a workspace that one can open. */
export function CanvasBrowser() {
  const workspace = useCurrentWorkspace();
  return workspace ? <Browser key={workspace.id} workspace={workspace} /> : null;
}

function Browser({ workspace }: { workspace: Workspace }) {
  const [text, setText] = useState("");
  const [onlyMine, setOnlyMine] = useState(false);
  const [asking, setAsking] = useState<Asking | null>(null);
  const query = useDeferredValue(text.trim());
  const { data, isError, hasNextPage, fetchNextPage, isFetchingNextPage } = useCanvases(
    workspace.id,
    query,
    onlyMine,
  );
  const canvases = data?.pages.flatMap((it) => it.items);
  const canCreate = workspace.role !== "GUEST";
  const close = () => setAsking(null);
  return (
    <div className="min-h-0 flex-1 overflow-y-auto">
      <div className="mx-auto flex max-w-6xl flex-col gap-5 p-6">
        <div className="flex flex-wrap items-center gap-3">
          <h1 className="mr-auto text-xl font-semibold">Canvases</h1>
          <label className="flex items-center gap-2 text-sm">
            <input
              type="checkbox"
              checked={onlyMine}
              onChange={(event) => setOnlyMine(event.target.checked)}
            />
            Only mine
          </label>
          <input
            type="search"
            aria-label="Find a canvas"
            placeholder="Find a canvas"
            maxLength={120}
            value={text}
            onChange={(event) => setText(event.target.value)}
            className="rounded-md border border-slate-300 px-3 py-1.5 text-sm"
          />
          {canCreate && (
            <Button look="primary" onClick={() => setAsking({ about: "create" })}>
              <Plus size={16} className="mr-1 inline align-text-bottom" />
              New canvas
            </Button>
          )}
        </div>
        {isError && <p className="text-sm text-red-700">The canvases did not load.</p>}
        {canvases?.length === 0 && (
          <p className="text-slate-600">
            {query ? "No canvas with this name." : "There are no canvases here yet."}
          </p>
        )}
        <ul className="grid grid-cols-[repeat(auto-fill,minmax(14rem,1fr))] gap-4">
          {canvases?.map((it) => (
            <Card
              key={it.id}
              canvas={it}
              workspace={workspace}
              onAsk={(about) => setAsking({ about, canvas: it })}
            />
          ))}
        </ul>
        {hasNextPage && (
          <Button
            className="self-center"
            disabled={isFetchingNextPage}
            onClick={() => void fetchNextPage()}
          >
            Show more
          </Button>
        )}
      </div>
      {asking?.about === "create" && <CreateDialog workspace={workspace} onClose={close} />}
      {asking?.about === "rename" && (
        <RenameDialog workspace={workspace} canvas={asking.canvas} onClose={close} />
      )}
      {asking?.about === "delete" && (
        <DeleteDialog workspace={workspace} canvas={asking.canvas} onClose={close} />
      )}
    </div>
  );
}

function Card({
  canvas,
  workspace,
  onAsk,
}: {
  canvas: CanvasSummary;
  workspace: Workspace;
  onAsk: (about: "rename" | "delete") => void;
}) {
  const { id, title, ownerId, lastEditedAt, hasThumbnail } = canvas;
  const me = useMe();
  const owner = useUserName(ownerId);
  const { data: thumbnail } = useCanvasThumbnail(id, lastEditedAt, hasThumbnail);
  const { duplicate } = useCanvasChanges(workspace.id);
  const mayDelete = ownerId === me.id || workspace.role === "OWNER" || workspace.role === "ADMIN";
  return (
    <li className="overflow-hidden rounded-lg border border-slate-200 hover:border-slate-400">
      <Link
        to={`/w/${workspace.slug}/canvas/${id}`}
        tabIndex={-1}
        aria-hidden
        className="flex h-36 items-center justify-center bg-slate-100 text-slate-400"
      >
        {thumbnail ? (
          <img src={thumbnail} alt="" className="size-full object-cover" />
        ) : (
          <Shapes size={32} />
        )}
      </Link>
      <div className="flex items-start gap-1 p-3">
        <div className="min-w-0 flex-1">
          <Link
            to={`/w/${workspace.slug}/canvas/${id}`}
            className="block truncate font-medium hover:underline"
          >
            {title}
          </Link>
          <p className="truncate text-xs text-slate-600">
            {ownerId === me.id ? "You" : owner}, {whenOf(lastEditedAt, me.timezone)}
          </p>
        </div>
        <Menu
          align="end"
          trigger={
            <IconButton label={`More about ${title}`}>
              <Ellipsis size={16} />
            </IconButton>
          }
        >
          <MenuItem onSelect={() => onAsk("rename")}>Rename</MenuItem>
          {workspace.role !== "GUEST" && (
            <MenuItem
              onSelect={() => duplicate.mutate(id, { onError: (error) => toast(errorText(error)) })}
            >
              Duplicate
            </MenuItem>
          )}
          {mayDelete && (
            <MenuItem danger onSelect={() => onAsk("delete")}>
              Delete
            </MenuItem>
          )}
        </Menu>
      </div>
    </li>
  );
}

function TitleForm({
  title,
  action,
  isPending,
  error,
  onSubmit,
}: {
  title: string;
  action: string;
  isPending: boolean;
  error: unknown;
  onSubmit: (title: string) => void;
}) {
  const [value, setValue] = useState(title);
  const submit = (event: FormEvent) => {
    event.preventDefault();
    onSubmit(value.trim());
  };
  return (
    <form className="flex flex-col gap-4" onSubmit={submit}>
      <Field
        label="Name"
        autoFocus
        autoComplete="off"
        maxLength={120}
        value={value}
        error={error ? errorText(error) : undefined}
        onChange={(event) => setValue(event.target.value)}
      />
      <Button
        type="submit"
        look="primary"
        className="self-end"
        disabled={!value.trim() || isPending}
      >
        {action}
      </Button>
    </form>
  );
}

function CreateDialog({ workspace, onClose }: { workspace: Workspace; onClose: () => void }) {
  const { create } = useCanvasChanges(workspace.id);
  const navigate = useNavigate();
  return (
    <Modal title="New canvas" onClose={onClose}>
      <TitleForm
        title=""
        action="Create"
        isPending={create.isPending}
        error={create.error}
        onSubmit={(title) =>
          create.mutate(title, {
            onSuccess: ({ id }) => void navigate(`/w/${workspace.slug}/canvas/${id}`),
          })
        }
      />
    </Modal>
  );
}

function RenameDialog({
  workspace,
  canvas,
  onClose,
}: {
  workspace: Workspace;
  canvas: CanvasSummary;
  onClose: () => void;
}) {
  const { rename } = useCanvasChanges(workspace.id);
  return (
    <Modal title="Rename the canvas" onClose={onClose}>
      <TitleForm
        title={canvas.title}
        action="Rename"
        isPending={rename.isPending}
        error={rename.error}
        onSubmit={(title) => rename.mutate({ id: canvas.id, title }, { onSuccess: onClose })}
      />
    </Modal>
  );
}

function DeleteDialog({
  workspace,
  canvas,
  onClose,
}: {
  workspace: Workspace;
  canvas: CanvasSummary;
  onClose: () => void;
}) {
  const { remove } = useCanvasChanges(workspace.id);
  return (
    <Modal title="Delete the canvas" onClose={onClose}>
      <p>“{canvas.title}” disappears for everyone who can open it now.</p>
      {remove.isError && (
        <p role="alert" className="text-sm text-red-700">
          {errorText(remove.error)}
        </p>
      )}
      <Button
        look="danger"
        className="self-end"
        disabled={remove.isPending}
        onClick={() => remove.mutate(canvas.id, { onSuccess: onClose })}
      >
        Delete
      </Button>
    </Modal>
  );
}
