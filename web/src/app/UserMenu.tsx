import { useQueryClient } from "@tanstack/react-query";
import { useNavigate } from "react-router";
import { useOutbox } from "@/features/chat";
import { disablePush } from "@/features/notifications";
import { errorText, useApi } from "@/shared/api";
import { useMe, useSession } from "@/shared/auth";
import { clearCanvasCopies } from "@/shared/lib";
import { useSocket } from "@/shared/realtime";
import { Menu, MenuItem, toast } from "@/shared/ui";
import { UserAvatar } from "@/shared/users";

export function UserMenu() {
  const me = useMe();
  const signOut = useSignOut();
  const navigate = useNavigate();
  return (
    <div className="border-t border-slate-200 p-2">
      <Menu
        trigger={
          <button
            type="button"
            className="flex w-full items-center gap-2 rounded px-2 py-1.5 text-sm hover:bg-slate-200"
          >
            <UserAvatar id={me.id} size={24} />
            <span className="truncate">{me.displayName}</span>
          </button>
        }
      >
        <MenuItem onSelect={() => void navigate("/settings/profile")}>Settings</MenuItem>
        <MenuItem onSelect={() => void signOut()}>Sign out</MenuItem>
      </Menu>
    </div>
  );
}

function useSignOut() {
  const api = useApi();
  const session = useSession();
  const socket = useSocket();
  const outbox = useOutbox();
  const queryClient = useQueryClient();
  return async () => {
    let next: string;
    // Before the session ends: whoever uses this browser next must not get these pushes.
    await disablePush(api).catch(() => undefined);
    try {
      next = await session.signOut();
    } catch (error) {
      toast(errorText(error));
      return;
    }
    socket.stop();
    await outbox.clear();
    await clearCanvasCopies().catch(() => undefined);
    queryClient.clear();
    window.location.assign(next);
  };
}
