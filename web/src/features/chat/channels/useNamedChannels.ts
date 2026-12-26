import type { Channel } from "@collab/api-client";
import { useMe } from "@/shared/auth";
import { useUserNames } from "@/shared/users";
import { useChannels } from "../queries";

export interface NamedChannel {
  channel: Channel;
  name: string;
}

/** The channels and DMs of the user by name, the most recent first. */
export function useNamedChannels(workspaceId: string): NamedChannel[] {
  const me = useMe();
  const channels = useChannels(workspaceId).data ?? [];
  const people = [...new Set(channels.flatMap((it) => it.dmUserIds ?? []))];
  const names = useUserNames(people);
  const nameOf = new Map(people.map((id, index) => [id, names[index] ?? ""]));
  return channels
    .map((channel) => {
      const others = (channel.dmUserIds ?? []).filter((it) => it !== me.id);
      const dm = others.map((it) => nameOf.get(it)).join(", ") || `${me.displayName} (you)`;
      return { channel, name: channel.kind === "DM" ? dm : (channel.name ?? "") };
    })
    .sort((a, b) => (b.channel.lastMessageAt ?? "").localeCompare(a.channel.lastMessageAt ?? ""));
}
