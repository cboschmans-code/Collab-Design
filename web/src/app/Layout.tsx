import { useEffect } from "react";
import { Outlet, useNavigate } from "react-router";
import { ChatProvider } from "@/features/chat";
import { renewPush, useLiveNotifications } from "@/features/notifications";
import { useApi } from "@/shared/api";
import { Button } from "@/shared/ui";
import { isAppPath, type OpenLink } from "../sw/push";
import { switchVersion, useWaitingVersion } from "./serviceWorker";

/** Around every screen of someone who is signed in. */
export function Layout() {
  const api = useApi();
  useLiveNotifications();
  useLinksOfPushes();
  useKeepPageOnDrop();
  useEffect(() => {
    renewPush(api).catch(() => undefined); // the next visit tries again
  }, [api]);
  return (
    <ChatProvider>
      <div className="flex h-dvh flex-col bg-white text-slate-900">
        <NewVersion />
        <div className="relative flex min-h-0 flex-1">
          <Outlet />
        </div>
      </div>
    </ChatProvider>
  );
}

function NewVersion() {
  const worker = useWaitingVersion((it) => it.worker);
  return (
    worker && (
      <div
        role="status"
        className="flex items-center justify-center gap-3 bg-accent-soft px-4 py-1.5 text-sm"
      >
        A new version is available.
        <Button onClick={() => switchVersion(worker)}>Reload</Button>
      </div>
    )
  );
}

/** A click on a system notification opens here what it is about. */
function useLinksOfPushes() {
  const navigate = useNavigate();
  useEffect(() => {
    if (!("serviceWorker" in navigator)) return;
    const { serviceWorker } = navigator;
    const onMessage = ({ data }: MessageEvent<Partial<OpenLink> | null>) => {
      if (data?.type === "open-link" && isAppPath(data.link)) void navigate(data.link);
    };
    serviceWorker.addEventListener("message", onMessage);
    return () => serviceWorker.removeEventListener("message", onMessage);
  }, [navigate]);
}

/** Without this, a file that lands beside its target replaces the whole app. */
function useKeepPageOnDrop() {
  useEffect(() => {
    const ignore = (event: DragEvent) => event.preventDefault();
    window.addEventListener("dragover", ignore);
    window.addEventListener("drop", ignore);
    return () => {
      window.removeEventListener("dragover", ignore);
      window.removeEventListener("drop", ignore);
    };
  }, []);
}
