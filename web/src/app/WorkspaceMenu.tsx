import type { Workspace } from "@collab/api-client";
import { ChevronDown } from "lucide-react";
import { useNavigate } from "react-router";
import { Menu, MenuItem } from "@/shared/ui";

export function WorkspaceMenu({
  workspace,
  onInvite,
}: {
  workspace: Workspace;
  onInvite: () => void;
}) {
  const navigate = useNavigate();
  const isAdmin = workspace.role === "OWNER" || workspace.role === "ADMIN";
  return (
    <div className="border-b border-slate-200 p-2">
      <Menu
        trigger={
          <button
            type="button"
            className="flex w-full items-center gap-1 rounded px-2 py-1.5 font-semibold hover:bg-slate-200"
          >
            <span className="truncate">{workspace.name}</span>
            <ChevronDown size={16} className="shrink-0" />
          </button>
        }
      >
        {isAdmin && <MenuItem onSelect={onInvite}>Invite people</MenuItem>}
        {isAdmin && (
          <MenuItem onSelect={() => void navigate(`/w/${workspace.slug}/admin/members`)}>
            Manage workspace
          </MenuItem>
        )}
        <MenuItem onSelect={() => void navigate("/?choose")}>Switch workspace</MenuItem>
      </Menu>
    </div>
  );
}
