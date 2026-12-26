import type { Workspace } from "@collab/api-client";
import { useState } from "react";
import { InviteDialog } from "@/features/workspaces";
import { errorText } from "@/shared/api";
import { useMe } from "@/shared/auth";
import { dateTimeOf } from "@/shared/lib";
import { Button, toast } from "@/shared/ui";
import { useUserNames } from "@/shared/users";
import { useInvitations, useInvited, useRevokeInvitation } from "./queries";
import { ROLE_NAMES, rolesToGive } from "./roles";

export function InvitationsTab({ workspace }: { workspace: Workspace }) {
  const me = useMe();
  const invitations = useInvitations(workspace.id);
  const invited = useInvited(workspace.id);
  const revoke = useRevokeInvitation(workspace.id);
  const [inviting, setInviting] = useState(false);
  const items = invitations.data ?? [];
  const names = useUserNames(items.map((it) => it.invitedBy));
  return (
    <div className="flex flex-col gap-4">
      <Button look="primary" className="self-start" onClick={() => setInviting(true)}>
        Invite people
      </Button>
      {invitations.isError && <p className="text-red-700">{errorText(invitations.error)}</p>}
      {invitations.data && items.length === 0 && (
        <p className="text-slate-600">No invitations are waiting for an answer.</p>
      )}
      <ul aria-label="Invitations" className="divide-y divide-slate-200">
        {items.map((it, index) => (
          <li key={it.id} className="flex items-center gap-3 py-2.5 text-sm">
            <div className="min-w-0 flex-1">
              <p className="truncate font-medium">{it.email}</p>
              <p className="text-slate-600">
                {ROLE_NAMES[it.role]}, invited by {names[index]}, until{" "}
                {dateTimeOf(it.expiresAt, me.timezone)}
              </p>
            </div>
            <Button
              disabled={revoke.isPending || !rolesToGive(workspace.role).includes(it.role)}
              onClick={() => revoke.mutate(it.id, { onError: (error) => toast(errorText(error)) })}
            >
              Revoke
            </Button>
          </li>
        ))}
      </ul>
      {inviting && (
        <InviteDialog
          workspace={workspace}
          onClose={() => {
            setInviting(false);
            invited();
          }}
        />
      )}
    </div>
  );
}
