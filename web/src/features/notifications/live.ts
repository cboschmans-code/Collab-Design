import type { Notification } from "@collab/api-client";
import { useQueryClient } from "@tanstack/react-query";
import { useEffect, useEffectEvent } from "react";
import { useLocation } from "react-router";
import { useSocket } from "@/shared/realtime";
import { addNotification, notificationsKeys, useMarkNotificationsRead } from "./queries";

/** The server does not say when a connection starts to listen, so ask once more a moment later. */
const CATCH_UP_MS = 1_000;

/** Keeps the bell up to date, whatever screen is open. */
export function useLiveNotifications() {
  const socket = useSocket();
  const queryClient = useQueryClient();
  const location = useLocation();
  const { mutate: markRead } = useMarkNotificationsRead();

  const receive = useEffectEvent((added: Notification) => {
    addNotification(queryClient, added);
    if (document.hasFocus() && isOnScreen(added.link, location)) markRead([added.id]);
  });

  useEffect(() => {
    let timer: ReturnType<typeof setTimeout>;
    const again = () => {
      clearTimeout(timer);
      timer = setTimeout(() => {
        void queryClient.invalidateQueries({ queryKey: notificationsKeys.list });
      }, CATCH_UP_MS);
    };
    if (socket.status.getState().online) again();
    const stop = [
      socket.status.subscribe(({ online }) => online && again()),
      socket.on("event", (event) => {
        if (event.type === "notification.created") receive(event.data);
        if (event.type === "resync") again();
      }),
    ];
    return () => {
      clearTimeout(timer);
      for (const it of stop) it();
    };
  }, [socket, queryClient]);
}

/** Whether the user is looking at the channel, thread or comment that a link goes to. */
export function isOnScreen(link: string, at: { pathname: string; search: string }): boolean {
  const target = new URL(link, window.location.origin);
  const thread = target.searchParams.get("thread");
  const here = new URLSearchParams(at.search);
  if (target.pathname !== at.pathname) return false;
  // Who has a canvas open does not see every comment on it.
  const comment = target.searchParams.get("comment");
  if (comment) return here.get("comment") === comment;
  // Around an older message, the newest ones are not on the screen.
  return thread ? here.get("thread") === thread : !here.has("m");
}
