import type { Member, Workspace, WorkspaceRole } from "@collab/api-client";
import { useDeferredValue, useState } from "react";
import { errorText } from "@/shared/api";
import { useMe } from "@/shared/auth";
import { Button, Modal } from "@/shared/ui";
import { UserAvatar } from "@/shared/users";
import { More } from "./More";
import { useAllMembers, useChangeRole, useRemoveMember } from "./queries";
import { ROLE_NAMES, rolesToGive } from "./roles";

export function MembersTab({ workspace }: { workspace: Workspace }) {
  const [text, setText] = useState("");
  const members = useAllMembers(workspace.id, useDeferredValue(text.trim()));
  const items = members.data?.pages.flatMap((it) => it.items) ?? [];
  return (
    <div className="flex flex-col gap-4">
      <input
        type="search"
        aria-label="Find members"
        placeholder="Name or email"
        value={text}
        onChange={(event) => setText(event.target.value)}
        className="max-w-sm rounded-md border border-slate-300 px-3 py-1.5"
      />
      {members.isError && <p className="text-red-700">{errorText(members.error)}</p>}
      {members.data && items.length === 0 && <p className="text-slate-600">Nobody found</p>}
      <ul aria-label="Members" className="divide-y divide-slate-200">
        {items.map((it) => (
          <MemberRow key={it.user.id} member={it} workspace={workspace} />
        ))}
      </ul>
      <More of={members} />
    </div>
  );
}

function MemberRow({
  member: { user, role },
  workspace,
}: {
  member: Member;
  workspace: Workspace;
}) {
  const me = useMe();
  const changeRole = useChangeRole(workspace.id);
  const [removing, setRemoving] = useState(false);
  const roles = rolesToGive(workspace.role);
  const mayChange = roles.includes(role);
  return (
    <li className="flex flex-wrap items-center gap-3 py-2.5 text-sm">
      <UserAvatar id={user.id} />
      <div className="min-w-0 flex-1">
        <p className="truncate font-medium">
          {user.displayName}
          {user.id === me.id && <span className="font-normal text-slate-500"> (you)</span>}
          {!user.active && <span className="font-normal text-slate-500"> (deactivated)</span>}
        </p>
        <p className="truncate text-slate-600">{user.email}</p>
      </div>
      <select
        aria-label={`Role of ${user.displayName}`}
        value={role}
        disabled={!mayChange || changeRole.isPending}
        onChange={(event) =>
          changeRole.mutate({ userId: user.id, role: event.target.value as WorkspaceRole })
        }
        className="rounded-md border border-slate-300 bg-white px-2 py-1 disabled:opacity-60"
      >
        {(mayChange ? roles : [role]).map((it) => (
          <option key={it} value={it}>
            {ROLE_NAMES[it]}
          </option>
        ))}
      </select>
      <Button disabled={!mayChange} onClick={() => setRemoving(true)}>
        Remove
      </Button>
      {changeRole.isError && (
        <p role="alert" className="w-full text-red-700">
          {errorText(changeRole.error)}
        </p>
      )}
      {removing && (
        <RemoveDialog
          workspace={workspace}
          userId={user.id}
          name={user.displayName}
          onClose={() => setRemoving(false)}
        />
      )}
    </li>
  );
}

function RemoveDialog({
  workspace,
  userId,
  name,
  onClose,
}: {
  workspace: Workspace;
  userId: string;
  name: string;
  onClose: () => void;
}) {
  const remove = useRemoveMember(workspace.id);
  return (
    <Modal title={`Remove ${name} from ${workspace.name}?`} onClose={onClose}>
      <p className="text-sm">
        {name} loses access to all its channels and files. Their messages stay.
      </p>
      {remove.isError && (
        <p role="alert" className="text-sm text-red-700">
          {errorText(remove.error)}
        </p>
      )}
      <div className="flex justify-end gap-2">
        <Button onClick={onClose}>Cancel</Button>
        <Button
          look="danger"
          disabled={remove.isPending}
          onClick={() => remove.mutate(userId, { onSuccess: onClose })}
        >
          Remove
        </Button>
      </div>
    </Modal>
  );
}
