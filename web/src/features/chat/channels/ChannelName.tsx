import type { Channel } from "@collab/api-client";
import { Hash, Lock } from "lucide-react";
import { useMe } from "@/shared/auth";
import { useUserNames } from "@/shared/users";

/** What to call a channel. DMs have no name of their own, only the people in them. */
export function useChannelName(channel: Channel): string {
  const me = useMe();
  const others = (channel.dmUserIds ?? []).filter((it) => it !== me.id);
  const names = useUserNames(others);
  if (channel.kind !== "DM") return channel.name ?? "";
  return names.join(", ") || `${me.displayName} (you)`;
}

export function ChannelIcon({ channel, size = 16 }: { channel: Channel; size?: number }) {
  return channel.visibility === "PRIVATE" ? (
    <Lock size={size} aria-label="Private channel" />
  ) : (
    <Hash size={size} aria-hidden />
  );
}
