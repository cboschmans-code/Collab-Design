import type { Workspace } from "@collab/api-client";
import { type FormEvent, useState } from "react";
import { errorText } from "@/shared/api";
import { Button, Field } from "@/shared/ui";
import { useSetLegalHold } from "./queries";

export function LegalHoldTab({ workspace }: { workspace: Workspace }) {
  const change = useSetLegalHold(workspace.id);
  const [reason, setReason] = useState("");
  const { legalHold } = workspace;

  function submit(event: FormEvent) {
    event.preventDefault();
    change.mutate(
      { enabled: !legalHold, ...(!legalHold && { reason: reason.trim() }) },
      { onSuccess: () => setReason("") },
    );
  }

  return (
    <form className="flex max-w-md flex-col gap-4" onSubmit={submit}>
      <p role="status" className="font-medium">
        {legalHold ? "This workspace is under legal hold." : "There is no legal hold."}
      </p>
      <p className="text-sm text-slate-600">
        During a legal hold, nothing is cleaned up for good: deleted messages and files are kept,
        and the workspace cannot be deleted. Everything looks the same for the members.
      </p>
      {!legalHold && (
        <Field
          label="Reason"
          hint="Goes into the audit log."
          maxLength={500}
          value={reason}
          onChange={(event) => setReason(event.target.value)}
        />
      )}
      {change.isError && (
        <p role="alert" className="text-sm text-red-700">
          {errorText(change.error)}
        </p>
      )}
      <Button
        type="submit"
        look={legalHold ? "danger" : "primary"}
        className="self-start"
        disabled={change.isPending || (!legalHold && !reason.trim())}
      >
        {legalHold ? "Lift the legal hold" : "Set a legal hold"}
      </Button>
    </form>
  );
}
