import type { Channel, Workspace } from "@collab/api-client";
import { BellOff, MessageSquarePlus, Plus, Shapes } from "lucide-react";
import { type ReactNode, useState } from "react";
import { NavLink } from "react-router";
import { useMe } from "@/shared/auth";
import { IconButton, Menu, MenuItem } from "@/shared/ui";
import { useChannels, usePresence } from "../queries";
import { BrowseChannelsDialog } from "./BrowseChannelsDialog";
import { ChannelIcon, useChannelName } from "./ChannelName";
import { CreateChannelDialog } from "./CreateChannelDialog";
import { NewDmDialog } from "./NewDmDialog";
import { PresenceDot } from "./PresenceDot";

type Dialog = "create" | "browse" | "dm" | null;

export function Sidebar({ workspace }: { workspace: Workspace }) {
  const { data: channels, isError } = useChannels(workspace.id);
  const [dialog, setDialog] = useState<Dialog>(null);
  usePresence(workspace.id);
  const isGuest = workspace.role === "GUEST";
  const close = () => setDialog(null);

  const open = (channels ?? []).filter((it) => it.kind === "CHANNEL" && !it.archived);
  const dms = (channels ?? [])
    .filter((it) => it.kind === "DM")
    .sort((a, b) => (b.lastMessageAt ?? "").localeCompare(a.lastMessageAt ?? ""));

  return (
    <nav aria-label="Workspace" className="flex flex-col gap-5 overflow-y-auto px-2 py-3">
      <NavLink
        to={`/w/${workspace.slug}/canvas`}
        className={({ isActive }) =>
          `flex items-center gap-2 rounded px-2 py-1 text-sm ${isActive ? "bg-accent text-white" : "text-slate-700 hover:bg-slate-200"}`
        }
      >
        <Shapes size={16} /> Canvases
      </NavLink>
      {isError && <p className="px-2 text-sm text-red-700">The channels did not load.</p>}
      <Section
        title="Channels"
        action={
          !isGuest && (
            <Menu trigger={<IconButton label="Add a channel" children={<Plus size={16} />} />}>
              <MenuItem onSelect={() => setDialog("create")}>Create a channel</MenuItem>
              <MenuItem onSelect={() => setDialog("browse")}>Browse channels</MenuItem>
            </Menu>
          )
        }
      >
        {open.map((it) => (
          <ChannelLink key={it.id} channel={it} slug={workspace.slug} />
        ))}
      </Section>
      <Section
        title="Direct messages"
        action={
          <IconButton label="New direct message" onClick={() => setDialog("dm")}>
            <MessageSquarePlus size={16} />
          </IconButton>
        }
      >
        {dms.map((it) => (
          <ChannelLink key={it.id} channel={it} slug={workspace.slug} />
        ))}
      </Section>
      {dialog === "create" && <CreateChannelDialog workspace={workspace} onClose={close} />}
      {dialog === "browse" && <BrowseChannelsDialog workspace={workspace} onClose={close} />}
      {dialog === "dm" && <NewDmDialog workspace={workspace} onClose={close} />}
    </nav>
  );
}

function Section({
  title,
  action,
  children,
}: {
  title: string;
  action: ReactNode;
  children: ReactNode;
}) {
  return (
    <section>
      <div className="flex items-center justify-between px-2 pb-1">
        <h2 className="text-xs font-semibold text-slate-600">{title}</h2>
        {action}
      </div>
      <ul>{children}</ul>
    </section>
  );
}

function ChannelLink({ channel, slug }: { channel: Channel; slug: string }) {
  const me = useMe();
  const name = useChannelName(channel);
  const { unreadCount = 0, mentionCount = 0, muted = false } = channel.membership ?? {};
  // In a DM, every message is meant for you.
  const badge = channel.kind === "DM" && !muted ? unreadCount : mentionCount;
  const others = (channel.dmUserIds ?? []).filter((it) => it !== me.id);
  return (
    <li>
      <NavLink
        to={`/w/${slug}/c/${channel.id}`}
        className={({ isActive }) =>
          `flex items-center gap-2 rounded px-2 py-1 text-sm ${
            isActive ? "bg-accent text-white" : "hover:bg-slate-200"
          } ${
            isActive ? "" : muted ? "text-slate-500" : "text-slate-700"
          } ${unreadCount > 0 && !muted ? "font-semibold" : ""}`
        }
      >
        <span className="flex w-4 justify-center">
          {channel.kind === "CHANNEL" ? (
            <ChannelIcon channel={channel} />
          ) : others.length > 1 ? (
            <span className="text-xs">{others.length}</span>
          ) : (
            <PresenceDot userId={others[0] ?? me.id} />
          )}
        </span>
        <span className="truncate">{name}</span>
        {muted && <BellOff size={14} role="img" aria-label="muted" className="shrink-0" />}
        {unreadCount > 0 && <span className="sr-only">{unreadCount} unread</span>}
        {badge > 0 && (
          <span
            aria-hidden
            className="ml-auto rounded-full bg-red-600 px-1.5 text-xs font-semibold text-white"
          >
            {badge >= 99 ? "99+" : badge}
          </span>
        )}
      </NavLink>
    </li>
  );
}
