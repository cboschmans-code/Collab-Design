import { Outlet } from "react-router";
import { ChatProvider } from "@/features/chat";

/** Around every screen of someone who is signed in. */
export function Layout() {
  return (
    <ChatProvider>
      <div className="flex h-dvh bg-white text-slate-900">
        <Outlet />
      </div>
    </ChatProvider>
  );
}
