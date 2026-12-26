import type { Workspace } from "@collab/api-client";
import { type FormEvent, useState } from "react";
import { errorText } from "@/shared/api";
import { Button, Field, toast } from "@/shared/ui";
import { DeleteWorkspace } from "./DeleteWorkspace";
import { useRenameWorkspace } from "./queries";

export function GeneralTab({ workspace }: { workspace: Workspace }) {
  const rename = useRenameWorkspace(workspace.id);
  const [name, setName] = useState(workspace.name);
  const wanted = name.trim();

  function submit(event: FormEvent) {
    event.preventDefault();
    rename.mutate(wanted, { onSuccess: () => toast("Saved") });
  }

  return (
    <>
      <form className="flex max-w-md flex-col gap-4" onSubmit={submit}>
        <Field
          label="Name"
          autoComplete="off"
          maxLength={80}
          value={name}
          error={rename.isError ? errorText(rename.error) : undefined}
          onChange={(event) => setName(event.target.value)}
        />
        <Field
          label="Address"
          value={workspace.slug}
          disabled
          hint="Part of every link. It cannot change."
        />
        <Button
          type="submit"
          look="primary"
          className="self-start"
          disabled={!wanted || wanted === workspace.name || rename.isPending}
        >
          Save
        </Button>
      </form>
      {workspace.role === "OWNER" && <DeleteWorkspace workspace={workspace} />}
    </>
  );
}
