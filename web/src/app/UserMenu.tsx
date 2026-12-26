import { useQueryClient } from "@tanstack/react-query";
import { useOutbox } from "@/features/chat";
import { errorText } from "@/shared/api";
import { useMe, useSession } from "@/shared/auth";
import { useSocket } from "@/shared/realtime";
import { Avatar, Menu, MenuItem, toast } from "@/shared/ui";

export function UserMenu() {
  const me = useMe();
  const signOut = useSignOut();
  return (
    <div className="border-t border-slate-200 p-2">
      <Menu
        trigger={
          <button
            type="button"
            className="flex w-full items-center gap-2 rounded px-2 py-1.5 text-sm hover:bg-slate-200"
          >
            <Avatar id={me.id} name={me.displayName} size={24} />
            <span className="truncate">{me.displayName}</span>
          </button>
        }
      >
        <MenuItem onSelect={() => void signOut()}>Sign out</MenuItem>
      </Menu>
    </div>
  );
}

function useSignOut() {
  const session = useSession();
  const socket = useSocket();
  const outbox = useOutbox();
  const queryClient = useQueryClient();
  return async () => {
    let next: string;
    try {
      next = await session.signOut();
    } catch (error) {
      toast(errorText(error));
      return;
    }
    socket.stop();
    await outbox.clear();
    queryClient.clear();
    window.location.assign(next);
  };
}
