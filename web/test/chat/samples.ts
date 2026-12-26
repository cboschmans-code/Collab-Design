import type { Channel, Message } from "@collab/api-client";
import { QueryClient } from "@tanstack/react-query";

export const ADA = "00000000-0000-7000-8000-00000000000a";
export const GRACE = "00000000-0000-7000-8000-00000000000b";
export const CHANNEL = "00000000-0000-7000-8000-0000000000c1";

export const id = (n: number) => `00000000-0000-7000-8000-${String(n).padStart(12, "0")}`;

export const message = (n: number, more: Partial<Message> = {}): Message => ({
  id: id(n),
  channelId: CHANNEL,
  threadRootId: null,
  authorId: GRACE,
  clientId: id(n + 5_000),
  text: `text ${n}`,
  mentions: [],
  mentionsEveryone: false,
  assetIds: [],
  replyCount: 0,
  participantIds: [],
  reactions: [],
  deleted: false,
  createdAt: new Date(Date.UTC(2026, 11, 26, 12, 0, n)).toISOString(),
  ...more,
});

export const channel = (more: Partial<Channel> = {}): Channel => ({
  id: CHANNEL,
  workspaceId: id(1),
  kind: "CHANNEL",
  name: "general",
  visibility: "PUBLIC",
  archived: false,
  memberCount: 2,
  membership: { role: "MEMBER", muted: false, unreadCount: 0, mentionCount: 0 },
  ...more,
});

export const queryClient = () => new QueryClient({ defaultOptions: { queries: { retry: false } } });
