import type { Notification } from "@collab/api-client";
import { AtSign, Bell as BellIcon, FileText, MessageCircle, MessageSquareText } from "lucide-react";
import { Popover } from "radix-ui";
import { useState } from "react";
import { useNavigate } from "react-router";
import { useMe } from "@/shared/auth";
import { whenOf } from "@/shared/lib";
import { Button, IconButton } from "@/shared/ui";
import { useMarkNotificationsRead, useNotifications } from "./queries";

const MAX_SHOWN = 99;
const ICONS = {
  MENTION: AtSign,
  DM: MessageCircle,
  THREAD_REPLY: MessageSquareText,
  DOC_SHARED: FileText,
};

export function Bell() {
  const [open, setOpen] = useState(false);
  const { data } = useNotifications();
  const unread = data?.pages[0]?.unreadCount ?? 0;
  return (
    <Popover.Root open={open} onOpenChange={setOpen}>
      <Popover.Trigger asChild>
        <IconButton
          label={unread > 0 ? `Notifications, ${unread} unread` : "Notifications"}
          className="relative"
        >
          <BellIcon size={18} />
          {unread > 0 && (
            <span
              aria-hidden
              className="absolute -top-0.5 -right-0.5 rounded-full bg-red-600 px-1 text-[0.65rem] leading-4 font-semibold text-white"
            >
              {unread > MAX_SHOWN ? `${MAX_SHOWN}+` : unread}
            </span>
          )}
        </IconButton>
      </Popover.Trigger>
      <Popover.Portal>
        <Popover.Content
          aria-label="Notifications"
          align="start"
          sideOffset={6}
          collisionPadding={8}
          className="z-30 flex max-h-[70dvh] w-[min(24rem,calc(100vw-1rem))] flex-col rounded-md border border-slate-200 bg-white shadow-lg"
        >
          <Panel unread={unread} onClose={() => setOpen(false)} />
        </Popover.Content>
      </Popover.Portal>
    </Popover.Root>
  );
}

function Panel({ unread, onClose }: { unread: number; onClose: () => void }) {
  const navigate = useNavigate();
  const { data, isError, hasNextPage, isFetchingNextPage, fetchNextPage } = useNotifications();
  const markRead = useMarkNotificationsRead();
  const items = data?.pages.flatMap((it) => it.items) ?? [];

  function openLink(it: Notification) {
    if (!it.readAt) markRead.mutate([it.id]);
    onClose();
    void navigate(it.link);
  }

  return (
    <>
      <div className="flex items-center justify-between border-b border-slate-200 px-4 py-2">
        <h2 className="font-semibold">Notifications</h2>
        <Button disabled={unread === 0} onClick={() => markRead.mutate(null)}>
          Mark all read
        </Button>
      </div>
      {isError && !data && (
        <p className="p-4 text-sm text-red-700">The notifications did not load.</p>
      )}
      {data && items.length === 0 && (
        <p className="p-4 text-sm text-slate-600">
          Mentions, direct messages and replies to you show up here.
        </p>
      )}
      <ul className="overflow-y-auto">
        {items.map((it) => (
          <li key={it.id}>
            <NotificationRow notification={it} onOpen={() => openLink(it)} />
          </li>
        ))}
        {hasNextPage && (
          <li className="flex justify-center p-2">
            <Button disabled={isFetchingNextPage} onClick={() => void fetchNextPage()}>
              Show older
            </Button>
          </li>
        )}
      </ul>
    </>
  );
}

function NotificationRow({
  notification: { kind, title, body, readAt, createdAt },
  onOpen,
}: {
  notification: Notification;
  onOpen: () => void;
}) {
  const me = useMe();
  const Icon = ICONS[kind];
  return (
    <button
      type="button"
      onClick={onOpen}
      className={`flex w-full gap-3 border-b border-slate-100 px-4 py-2.5 text-left text-sm hover:bg-slate-50 ${readAt ? "" : "bg-accent-soft"}`}
    >
      <Icon size={16} aria-hidden className="mt-0.5 shrink-0 text-slate-500" />
      <span className="min-w-0 flex-1">
        <span className="flex justify-between gap-2">
          <span className={`truncate ${readAt ? "" : "font-semibold"}`}>{title}</span>
          <time dateTime={createdAt} className="shrink-0 text-xs text-slate-500">
            {whenOf(createdAt, me.timezone)}
          </time>
        </span>
        <span className="line-clamp-2 break-words text-slate-600">{body || "Sent a file"}</span>
        {!readAt && <span className="sr-only">Unread</span>}
      </span>
    </button>
  );
}
