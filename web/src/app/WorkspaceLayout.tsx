import { Menu as MenuIcon } from "lucide-react";
import { useEffect, useState } from "react";
import { Link, Outlet, useLocation, useParams } from "react-router";
import { Sidebar } from "@/features/chat";
import { Bell } from "@/features/notifications";
import { InviteDialog, useCurrentWorkspace, useGone } from "@/features/workspaces";
import { remember } from "@/shared/lib";
import { useOnline } from "@/shared/realtime";
import { IconButton, Notice } from "@/shared/ui";
import { SearchBox } from "./SearchBox";
import { UserMenu } from "./UserMenu";
import { WorkspaceMenu } from "./WorkspaceMenu";

export function WorkspaceLayout() {
  const workspace = useCurrentWorkspace();
  const [inviting, setInviting] = useState(false);
  const { pathname } = useLocation();
  const params = useParams();
  const gone = useGone((it) => it.names[params.slug ?? ""]);
  // On a small screen, the list covers the channel until something is chosen.
  const [openAt, setOpenAt] = useState<string | null>(null);
  const showList = openAt === pathname;
  const slug = workspace?.slug;
  useEffect(() => {
    if (slug) remember("workspace", slug);
  }, [slug]);

  if (workspace === undefined) return null;
  if (workspace === null) {
    return (
      <Notice title={gone ? "This workspace was deleted" : "Workspace not found"}>
        <p className="text-slate-600">
          {gone
            ? `An owner can still restore ${gone}.`
            : "It does not exist, or you are not a member."}
        </p>
        <Link to="/?choose" className="text-accent underline">
          Your workspaces
        </Link>
      </Notice>
    );
  }
  return (
    <>
      <div
        className={`w-64 shrink-0 flex-col border-r border-slate-200 bg-slate-100 max-md:absolute max-md:inset-y-0 max-md:z-30 max-md:shadow-xl md:flex ${showList ? "flex" : "hidden"}`}
      >
        <WorkspaceMenu workspace={workspace} onInvite={() => setInviting(true)} />
        <div className="flex items-center gap-1 px-2 pt-2">
          <SearchBox workspace={workspace} />
          <Bell />
        </div>
        <div className="flex min-h-0 flex-1 flex-col">
          <Sidebar key={workspace.id} workspace={workspace} />
        </div>
        <UserMenu />
      </div>
      {showList && (
        <button
          type="button"
          aria-label="Close the list"
          className="absolute inset-0 z-20 bg-slate-900/40 md:hidden"
          onClick={() => setOpenAt(null)}
        />
      )}
      <main className="flex min-w-0 flex-1 flex-col">
        <ConnectionBar />
        <div className="border-b border-slate-200 px-2 py-1 md:hidden">
          <IconButton label="Channels" onClick={() => setOpenAt(pathname)}>
            <MenuIcon size={20} />
          </IconButton>
        </div>
        <Outlet />
      </main>
      {inviting && <InviteDialog workspace={workspace} onClose={() => setInviting(false)} />}
    </>
  );
}

const PATIENCE_MS = 3_000;

/** Says so when the live connection stays away for longer than a moment. */
function ConnectionBar() {
  const online = useOnline();
  return online ? null : <Offline />;
}

function Offline() {
  const [visible, setVisible] = useState(false);
  useEffect(() => {
    const timer = setTimeout(() => setVisible(true), PATIENCE_MS);
    return () => clearTimeout(timer);
  }, []);
  return (
    visible && (
      <p role="status" className="bg-amber-100 px-4 py-1.5 text-center text-sm">
        No connection. Trying again…
      </p>
    )
  );
}
