import { useState } from "react";
import { Link, Navigate, useSearchParams } from "react-router";
import { remembered } from "@/shared/lib";
import { Button, Notice } from "@/shared/ui";
import { CreateWorkspaceDialog } from "./CreateWorkspaceDialog";
import { DeletedWorkspaces } from "./DeletedWorkspaces";
import { useWorkspaces } from "./queries";

/** Goes to the last workspace, unless the user came to choose one: `/?choose`. */
export function WorkspacePicker() {
  const { data: workspaces, isError, refetch } = useWorkspaces();
  const [params] = useSearchParams();
  const [creating, setCreating] = useState(false);

  if (isError) {
    return (
      <Notice title="Your workspaces did not load">
        <Button onClick={() => void refetch()}>Try again</Button>
      </Notice>
    );
  }
  if (!workspaces) return null;

  const last = workspaces.find((it) => it.slug === remembered("workspace"));
  const only = workspaces.length === 1 ? workspaces[0] : undefined;
  const target = last ?? only;
  if (target && !params.has("choose")) return <Navigate to={`/w/${target.slug}`} replace />;

  return (
    <div className="m-auto flex w-full max-w-md flex-col gap-4 p-6">
      <h1 className="text-xl font-semibold">
        {workspaces.length > 0 ? "Choose a workspace" : "Welcome to Collab"}
      </h1>
      {workspaces.length === 0 && (
        <p className="text-slate-600">
          You are not in a workspace yet. Ask a colleague to invite you, or start one.
        </p>
      )}
      <ul className="flex flex-col gap-2">
        {workspaces.map((it) => (
          <li key={it.id}>
            <Link
              to={`/w/${it.slug}`}
              className="block rounded-md border border-slate-300 px-4 py-3 font-medium hover:bg-slate-50"
            >
              {it.name}
            </Link>
          </li>
        ))}
      </ul>
      <Button
        look={workspaces.length > 0 ? "plain" : "primary"}
        className="self-start"
        onClick={() => setCreating(true)}
      >
        Create a workspace
      </Button>
      <DeletedWorkspaces />
      {creating && <CreateWorkspaceDialog onClose={() => setCreating(false)} />}
    </div>
  );
}
