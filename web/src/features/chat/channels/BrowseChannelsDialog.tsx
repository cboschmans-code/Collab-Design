import type { Workspace } from "@collab/api-client";
import { useState } from "react";
import { Link } from "react-router";
import { Modal } from "@/shared/ui";
import { useJoinableChannels } from "../queries";

export function BrowseChannelsDialog({
  workspace,
  onClose,
}: {
  workspace: Workspace;
  onClose: () => void;
}) {
  const { data: channels } = useJoinableChannels(workspace.id);
  const [text, setText] = useState("");
  const shown = channels?.filter(
    (it) => !it.archived && it.name?.includes(text.trim().toLowerCase()),
  );
  return (
    <Modal title="Browse channels" onClose={onClose}>
      <input
        aria-label="Find a channel"
        placeholder="Find a channel"
        value={text}
        onChange={(event) => setText(event.target.value)}
        className="rounded-md border border-slate-300 px-3 py-1.5"
      />
      <ul>
        {shown?.map((it) => (
          <li key={it.id}>
            <Link
              to={`/w/${workspace.slug}/c/${it.id}`}
              onClick={onClose}
              className="block rounded px-2 py-2 hover:bg-slate-100"
            >
              <span className="font-medium">#{it.name}</span>{" "}
              <span className="text-sm text-slate-500">
                {it.memberCount} {it.memberCount === 1 ? "member" : "members"}
              </span>
              {it.topic && <p className="truncate text-sm text-slate-600">{it.topic}</p>}
            </Link>
          </li>
        ))}
      </ul>
      {shown?.length === 0 && (
        <p className="text-sm text-slate-600">
          {text ? "No channel with this name." : "You are in every public channel."}
        </p>
      )}
    </Modal>
  );
}
