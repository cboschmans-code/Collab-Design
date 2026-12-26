import type { Workspace } from "@collab/api-client";
import { type FormEvent, useState } from "react";
import { errorText } from "@/shared/api";
import { Button, Field, Modal } from "@/shared/ui";
import { useDeleteWorkspace } from "./queries";

export function DeleteWorkspace({ workspace }: { workspace: Workspace }) {
  const [asking, setAsking] = useState(false);
  return (
    <section className="mt-8 flex max-w-md flex-col gap-3 border-t border-slate-200 pt-6">
      <h2 className="font-medium">Delete workspace</h2>
      {workspace.legalHold ? (
        <p className="text-sm text-slate-600">
          This is not possible during a legal hold. Lift the legal hold first.
        </p>
      ) : (
        <>
          <p className="text-sm text-slate-600">
            Everyone loses access at once. An owner can restore the workspace for 30 days. After
            that, all messages, canvases and files are erased for good.
          </p>
          <Button look="danger" className="self-start" onClick={() => setAsking(true)}>
            Delete workspace
          </Button>
        </>
      )}
      {asking && <Confirm workspace={workspace} onClose={() => setAsking(false)} />}
    </section>
  );
}

function Confirm({ workspace, onClose }: { workspace: Workspace; onClose: () => void }) {
  const remove = useDeleteWorkspace(workspace);
  const [typed, setTyped] = useState("");
  const isRight = typed.trim() === workspace.name;

  function submit(event: FormEvent) {
    event.preventDefault();
    if (isRight) remove.mutate();
  }

  return (
    <Modal title={`Delete ${workspace.name}?`} onClose={onClose}>
      <form className="flex flex-col gap-4" onSubmit={submit}>
        <Field
          label={`Type “${workspace.name}” to confirm`}
          autoComplete="off"
          value={typed}
          error={remove.isError ? errorText(remove.error) : undefined}
          onChange={(event) => setTyped(event.target.value)}
        />
        <div className="flex justify-end gap-2">
          <Button onClick={onClose}>Cancel</Button>
          <Button type="submit" look="danger" disabled={!isRight || remove.isPending}>
            Delete
          </Button>
        </div>
      </form>
    </Modal>
  );
}
