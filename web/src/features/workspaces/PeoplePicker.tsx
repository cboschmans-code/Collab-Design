import type { User } from "@collab/api-client";
import { X } from "lucide-react";
import { useDeferredValue, useState } from "react";
import { Avatar } from "@/shared/ui";
import { useMembers } from "./queries";

/** Choose people of a workspace by typing part of their name or email. */
export function PeoplePicker({
  workspaceId,
  chosen,
  onChange,
  exclude,
  max,
}: {
  workspaceId: string;
  chosen: User[];
  onChange: (users: User[]) => void;
  exclude: string[];
  max: number;
}) {
  const [text, setText] = useState("");
  const { data: members } = useMembers(workspaceId, useDeferredValue(text.trim()));
  const hidden = new Set([...exclude, ...chosen.map((it) => it.id)]);
  const offered = (members ?? []).map((it) => it.user).filter((it) => !hidden.has(it.id));

  return (
    <div className="flex flex-col gap-2">
      {chosen.length > 0 && (
        <ul className="flex flex-wrap gap-1.5">
          {chosen.map((it) => (
            <li key={it.id}>
              <button
                type="button"
                aria-label={`Remove ${it.displayName}`}
                onClick={() => onChange(chosen.filter((other) => other.id !== it.id))}
                className="flex items-center gap-1 rounded-full bg-accent-soft px-2.5 py-1 text-sm hover:bg-slate-200"
              >
                {it.displayName} <X size={14} />
              </button>
            </li>
          ))}
        </ul>
      )}
      <input
        aria-label="Find people"
        placeholder="Name or email"
        value={text}
        disabled={chosen.length >= max}
        onChange={(event) => setText(event.target.value)}
        className="rounded-md border border-slate-300 px-3 py-1.5"
      />
      <ul className="max-h-56 overflow-y-auto">
        {offered.map((it) => (
          <li key={it.id}>
            <button
              type="button"
              disabled={chosen.length >= max}
              onClick={() => {
                onChange([...chosen, it]);
                setText("");
              }}
              className="flex w-full items-center gap-2 rounded px-2 py-1.5 text-left text-sm hover:bg-slate-100"
            >
              <Avatar id={it.id} name={it.displayName} size={24} />
              <span className="font-medium">{it.displayName}</span>
              <span className="truncate text-slate-500">{it.email}</span>
            </button>
          </li>
        ))}
        {members && offered.length === 0 && (
          <li className="px-2 py-1.5 text-sm text-slate-500">Nobody found</li>
        )}
      </ul>
    </div>
  );
}
