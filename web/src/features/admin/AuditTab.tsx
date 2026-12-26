import type { AuditEntry, Workspace } from "@collab/api-client";
import { useState } from "react";
import { errorText } from "@/shared/api";
import { useMe } from "@/shared/auth";
import { dateTimeOf } from "@/shared/lib";
import { SelectField } from "@/shared/ui";
import { useUserNames } from "@/shared/users";
import { ACTIONS, auditText } from "./auditText";
import { More } from "./More";
import { useAuditLog } from "./queries";

export function AuditTab({ workspace }: { workspace: Workspace }) {
  const [action, setAction] = useState("");
  const log = useAuditLog(workspace.id, action);
  const items = log.data?.pages.flatMap((it) => it.items) ?? [];
  return (
    <div className="flex flex-col gap-4">
      <SelectField
        label="Show"
        className="max-w-xs"
        value={action}
        onChange={(event) => setAction(event.target.value)}
      >
        <option value="">Everything</option>
        {Object.entries(ACTIONS).map(([value, label]) => (
          <option key={value} value={value}>
            {label}
          </option>
        ))}
      </SelectField>
      {log.isError && <p className="text-red-700">{errorText(log.error)}</p>}
      {log.data && items.length === 0 && <p className="text-slate-600">Nothing yet.</p>}
      <Entries items={items} />
      <More of={log} />
    </div>
  );
}

function Entries({ items }: { items: AuditEntry[] }) {
  const me = useMe();
  const people = [
    ...new Set(
      items.flatMap((it) => [
        ...(it.actorId ? [it.actorId] : []),
        // For other actions this is an invitation, or nothing.
        ...(it.targetId && isAboutPerson(it.action) ? [it.targetId] : []),
      ]),
    ),
  ];
  const names = useUserNames(people);
  const nameOf = (id?: string | null) => names[people.indexOf(id ?? "")] ?? "someone";
  return (
    <ul aria-label="Audit log" className="divide-y divide-slate-200">
      {items.map((it) => (
        <li key={it.id} className="py-2.5 text-sm">
          <p className="break-words">
            <span className="font-medium">{it.actorId ? nameOf(it.actorId) : "Collab"}</span>{" "}
            {auditText(it, nameOf(it.targetId))}
          </p>
          <time dateTime={it.createdAt} className="text-xs text-slate-500">
            {dateTimeOf(it.createdAt, me.timezone)}
          </time>
        </li>
      ))}
    </ul>
  );
}

const isAboutPerson = (action: string) => action.startsWith("MEMBER_") || action === "ROLE_CHANGED";
