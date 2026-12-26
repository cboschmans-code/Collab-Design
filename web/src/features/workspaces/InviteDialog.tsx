import type { Workspace } from "@collab/api-client";
import { type FormEvent, useState } from "react";
import { errorText } from "@/shared/api";
import { Button, Modal, toast } from "@/shared/ui";
import { useInvite } from "./queries";

export function InviteDialog({
  workspace,
  onClose,
}: {
  workspace: Workspace;
  onClose: () => void;
}) {
  const invite = useInvite(workspace.id);
  const [text, setText] = useState("");
  const [role, setRole] = useState<"MEMBER" | "GUEST">("MEMBER");
  const emails = text.split(/[\s,;]+/).filter(Boolean);

  function submit(event: FormEvent) {
    event.preventDefault();
    invite.mutate(
      { emails, role },
      {
        onSuccess: ({ added, invited }) => {
          const parts = [
            added.length > 0 && `${added.length} added`,
            invited.length > 0 && `${invited.length} invited`,
          ];
          toast(parts.filter(Boolean).join(", ") || "They are in this workspace already");
          onClose();
        },
      },
    );
  }

  return (
    <Modal title={`Invite people to ${workspace.name}`} onClose={onClose}>
      <form className="flex flex-col gap-4" onSubmit={submit}>
        <label className="flex flex-col gap-1 text-sm font-medium">
          Email addresses
          <textarea
            autoFocus
            rows={3}
            value={text}
            onChange={(event) => setText(event.target.value)}
            placeholder="ada@example.com, grace@example.com"
            className="rounded-md border border-slate-300 px-3 py-1.5 text-base font-normal"
          />
        </label>
        <label className="flex flex-col gap-1 text-sm font-medium">
          As
          <select
            value={role}
            onChange={(event) => setRole(event.target.value === "GUEST" ? "GUEST" : "MEMBER")}
            className="rounded-md border border-slate-300 bg-white px-3 py-1.5 font-normal"
          >
            <option value="MEMBER">Member: sees all public channels</option>
            <option value="GUEST">Guest: sees only channels they are added to</option>
          </select>
        </label>
        {invite.isError && <p className="text-sm text-red-700">{errorText(invite.error)}</p>}
        <Button
          type="submit"
          look="primary"
          className="self-end"
          disabled={emails.length === 0 || invite.isPending}
        >
          Invite
        </Button>
      </form>
    </Modal>
  );
}
